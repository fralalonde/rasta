# Engine

What runs today. Blunt.

## Stack

- JDK 25 target (release 25 bytecode; Foreign Function & Memory API is final)
- GraalVM Truffle `truffle-api` 25.0.5.1 (language provider plus node DSL specializations)
- `org.graalvm.polyglot.Context` host embed. Plain shaded jars for CLIs.
- Maven 4.0.0-rc-7 inside `jah` (embedded via `MavenCling`)
- Gson 2.14.0 for LSP framing/JSON
- JUnit 5 for engine tests
- GitHub Actions CI: `mvn -B -ntp verify`, example smoke runs, extension syntax check,
  `jah new` smoke

## rasta-lang

```
RastaLanguage (@TruffleLanguage.Registration)
  parse(ParsingRequest) -> Lexer -> Parser -> syntax AST (rasta.lang.nodes)
  -> ModuleGraph loader (entry + explicit imports; source-root and bundled std)
  -> TypeChecker (module-aware)
  -> Resolver/compiler -> runtime tree (rasta.lang.runtime) + FrameDescriptor
  returns RastaRootNode.getCallTarget()
RastaRootNode
  writes builtin slots + executes compiled top-level program + auto-calls zero-arg main()
  result crosses polyglot edge via RastaValues.toInterop (Unit = TruffleObject marker)
```

- Parsed syntax nodes live in `rasta.lang.nodes`; compiled execution nodes live in
  `rasta.lang.runtime` and extend `RastaNode` with `execute(VirtualFrame)`,
  `executeLong`, `executeDouble`, and `executeBoolean` primitive helpers.
- `Resolver` assigns every lexical binding a Truffle frame slot in its function/root
  `FrameDescriptor`. Blocks share their function frame with unique slots for shadowing;
  closures capture materialized parent frames only when they reference outer slots and
  access outer bindings through lexical depth. Non-capturing closures reuse a singleton
  `RastaFunction`. Dread spawns receive deep-copied frame-chain snapshots so child
  mutations stay isolated.
- `RastaFunction` = closure (`name`, `arity`, direct `CallTarget`, captured frame) or
  builtin. Each function/lambda declaration compiles once to a `RastaFunctionRootNode`
  call target. Calls use one array layout `[capturedFrame, arg0, ...]`; uncaptured
  parameters read the argument array directly through `ParamNode`, and only captured
  parameters copy into frame slots using a compile-time `paramMask`. `CallNode` uses DSL
  specializations with a compilation-final monomorphic `DirectCallNode` cache and an
  `IndirectCallNode` fallback. Calls catch internal `ReturnSignal` (not a language error).
- Source locations: `Resolver` attaches `RastaSourceLocation` to compiled runtime nodes
  and `RastaFunctionMetadata` (function name, parameter names, source) to each
  `FrameDescriptor`. Diagnostics and panic-site lookup stay attached to the syntax that
  produced the node.
- `org.graalvm.truffle:truffle-runtime` supplies the optimizing HotSpot/JVMCI Truffle
  runtime for JVM runs (`-XX:+UseJVMCICompiler` on GraalVM); Native Image builds exclude
  the HotSpot runtime/compiler jars and use GraalVM's own Truffle support. `@ExplodeLoop`
  on child-array loops lets partial evaluation inline node children; Java FFI reflection
  and exception translation are `@TruffleBoundary` slow paths.
- Arithmetic, equality, comparisons, unary negation/not, truthy conditions, literal pattern
  tests, and calls use Truffle DSL specializations (`@Specialization`, `@Cached`). Primitive
  values stay unboxed through arithmetic and control-flow fast paths; frame slots store
  longs/doubles/booleans directly when written.
- Pattern matching compiles to pattern nodes that write bindings into arm frame slots;
  literal tests are DSL-specialized and union/enum/tuple/struct/`Err` patterns are compiled
  directly without environment maps or temporary HashMaps. Union/enum path patterns cache
  the resolved variant identity and type; a same-type variant mismatch returns false on one
  identity check after warm-up. Duplicate pattern bindings are detected at compile time and
  bindings write slots without re-checking on the hot path.
- Modules: `ModuleGraph` parses the entry source and explicit `use` imports from the source
  root or bundled `/std` resources, rejects missing/private/duplicate items and import
  cycles, and returns modules in dependency-first order. `TypeChecker.checkModules` shares
  global type/trait/give tables keyed by module-qualified names while checking each module
  with its own source name and import scope. `Resolver.compileModules` plans all module
  scopes in one root frame, aliases imported public bindings to dependency slots, compiles
  dependencies before the root, and qualifies runtime type/trait names by module prefix.
  Single-file programs bypass the multi-module path and preserve existing behavior.
- Syntax: `fn`, `let`, `mut`; `use` imports and `pub` exports; unit literal `()`;
  `bitset of Enum` / `bitset of 0..N` with `[elements]` literals, `|`/`&`/`-`/`in`; native
  Text methods; `while cond { body }` and `for name in iterable { body }` loops with
  `break`/`continue`; enum/struct/union/tuple support; `match` expressions with guards,
  bindings, literal/tuple/struct/union/enum/`Err` patterns.
- Debugger: `RastaDebugger` installs a debug session and sets the compile-time hook
  flag. `Resolver` then wraps compiled statements in `DebugStatementNode`, which checks
  breakpoints/step conditions against `RastaSourceLocation` before executing; normal
  runs emit no hooks. Pauses capture `RastaCallStack` frames/locals (including captured
  closure frames), block the debuggee thread on a monitor, and let the DAP server service
  stack/scopes/variables/evaluate/step requests. `DebugExpressionEvaluator` evaluates
  expressions over captured real values. `RastaPanic` and `Err` creation notify the
  debugger for exception stops. `jah debug` runs `rasta.jah.DapServer` over
  stdin/stdout with a dedicated ordered writer thread.
- Bitsets: `Type.BitsetType` stores enum or range domain metadata. Literals compile to
  `BitsetLitNode` over `RastaBitset` word masks (one 64-bit word per 64 domain elements);
  `|`/`&` and `-` run word-wise, `in` tests a bit, equality compares domain + words, and
  `ForNode` iterates set ordinals (enum variants or range integers). Enum bitsets bridge
  directly with enum ordinals and companion union tag enums.
- Text methods and core I/O: native `FieldNode` methods implement `trim`, case conversion,
  search, replace, substring, index, and repeat on Text. Core builtins add `readln`,
  `getenv`, and stderr/write helpers backed by the language context streams.
- Loops: `WhileNode` and `ForNode` catch internal `BreakSignal`/`ContinueSignal`
  control-flow exceptions from `BreakNode`/`ContinueNode`. `ForNode` iterates tuples
  directly and otherwise resolves `next(self)` through `FieldNode` and the trait registry,
  writing each item into a scoped frame slot (`for:name`, stripped by call-stack local
  reporting). The checker tracks loop depth per function/lambda/method/spawn boundary and
  validates tuple joins and the `next(self) -> T | ()` iterator protocol before execution.
- Uniform postfix methods: `FieldNode` resolves fields first, then binds a lexical
  function/builtin as a method with the receiver prepended (`shape.kind()` -> `kind(shape)`).
  Bound methods use lightweight `RastaBoundMethod` objects; postfix `.len()` on `Text` and
  tuples has a direct fast path with the general field lookup as fallback.
- Errors: `RastaPanic extends AbstractTruffleException` carries the panic reason plus
  structured `location()`, `frames()` (`RastaStackFrame` function/location/locals), and
  `stackTraceText()`; `panic(msg)` builtin throws it. `Err(value)` builtin returns
  `RastaErr` with `.value`. Runtime mistakes (type, arity, unbound, divide by zero, bad
  field/index) also throw located `RastaPanic`. Postfix `!` (`UnwrapNode`) returns success
  values and turns `Err` payloads (including Java exceptions) into `RastaPanic`. Postfix
  `?` (`QuestionNode`) catches `RastaJavaRuntime` from foreign calls and returns
  `RastaErr(RastaJavaObject(throwable))`; uncaught Java runtime exceptions are
  `RastaPanic` subclasses with the same stack metadata. Panics are delivered to the caller
  or thread handler; CLI prints `panic: reason` then `at function (file:line:col)` frames.
- Runtime stack capture happens only on the panic path: `RastaCallStack` walks active
  `Truffle` frames with `iterateFrames`, reads `FrameDescriptor` metadata for function
  names and parameters, resolves caller call sites through call-node parents, and snapshots
  inspectable locals. `RastaPanic` exports interop members (`reason`, `location`, `source`,
  `line`, `column`, `stack_trace`, `frames`) so polyglot tooling reads structured frames.
  `DreadNode` enters the `TruffleContext` on each virtual thread and `RastaLanguage` allows
  that thread access, so child tasks execute function call targets normally and keep child
  frames in panic diagnostics.
- `RastaSyntaxException` carries source/line/column/reason; CLI formats `file:line:col: reason`,
  LSP converts to diagnostics; CLI prints `error: ...` for syntax.
- Enums: `RastaEnumType` + `RastaEnumValue`; parser `enum Name { ... }`; variants bound in
  frame slots and qualified via `FieldNode`; `ord`/`succ`/`pred` builtins; same-type ordinal compare.
- Tuples: `RastaTuple`, `TupleNode`; `.0`/`.1` via `FieldNode`; float-token split handles `.0.1`.
- Structs: `RastaStructType`, `RastaStructValue`, `StructDeclNode`, `StructLitNode`; field
  types parsed as token strings for now; runtime checks field names exact.
- Declared unions: `UnionDeclNode` declares `RastaUnionType`; variants are `RastaUnionVariant`
  with ordinal and payload type strings. Runtime values use a Java sealed interface
  `RastaUnionValue permits RastaUnionUnit, RastaUnionTuple` (bootstrap mirror of lowering a
  declared union to a sealed interface with one record per variant). Tuple variants store
  one/two payloads inline and expose indexed payload access, materializing payload lists
  only when needed. Field access on a union type yields unit values or cached constructor
  functions (`Shape.Point`, `Shape.Circle(1.5)`). `discriminant(value)` builtin returns a
  `RastaEnumValue` of companion `Name.Tag` enum; union values compare structurally and
  print `Shape.Circle(1.5)`.
- `DreadNode` snapshots frame chains per spawn via `FrameSnapshot`, enters the current
  `TruffleContext` while each `SpawnNode` runs on a named virtual thread
  (`Thread.ofVirtual().name(...).start(...)`), joins all threads, and rethrows panics from
  the shared failure array without losing their captured frames.
- Parser errors and panics are guest exceptions; CLI catches `PolyglotException` through
  `RastaErrors.format` and prints `error:` for syntax, `panic:` for runtime panics.
- Match expressions: parsed with `rasta.lang.patterns.RastaPattern` (wildcard, bind,
  literal, tuple, struct, path/constant, enum/union variant, `Err`), then compiled to
  `MatchNode` + `MatchArm` + runtime pattern nodes. Pattern bindings write frame slots;
  guards use specialized `TruthyNode` evaluation after binding.
- Reflection: `RastaReflection` record built by `reflect(value)`; exposes `kind`, `name`,
  `arity`, field and variant metadata as fields; `FieldNode` reads them. Covers Rasta
  values and type handles, tuples, `Err`, functions, reflection itself, and Java wrappers.
- Rust native FFI: `Builtins.rustLibrary` calls `RastaRustLibrary.load`, which resolves a
  library file or crate directory (`target/release`, then `target/debug`), loads it with
  the Foreign Function & Memory API, checks optional ABI version `1`, and caches downcall
  handles. It marshals the 24-byte tagged `RastaValue` struct, borrows UTF-8 input text,
  copies returned text and calls `rasta_ffi_release`, maps status `0` to a value, `1` to
  `RastaErr(payload)`, and `2` to `RastaPanic`. Handles are `RastaRustHandle` values with
  explicit `.release()` calling `rasta_ffi_drop_handle`; released handles fail before
  crossing the boundary. `RastaRustFunction` implements `RastaCallable`, and `FieldNode`
  handles library member lookup and handle `.release()`/`.id`. See [rust-ffi.md](rust-ffi.md).
- Java FFI: `javaClass(name)` -> `RastaJavaClass`; class handles expose `.new` and static
  members, instances `RastaJavaObject` expose fields and instance methods. `JavaFfi` +
  `RastaJavaCallable` cache resolved overloads and invoke through `MethodHandle`s with
  argument conversion into one array; caller-sensitive methods such as `Class.forName` use
  reflection fallback. Checked Java exceptions return `RastaErr(RastaJavaObject(exception))`;
  RuntimeException throws `RastaJavaRuntime` (panic unless wrapped by `?`); Error panics; Java
  null maps to `()`.
- References: `ref expr` constructs `RastaRef`, a synchronized mutable cell with `.get()`/
  `.set()` bound methods; `mut` bindings keep frame snapshot semantics while `RastaRef`
  handles are copied and shared across closures/dread snapshots.
- Concurrency runtime: native `RastaChannel` (`channel()`) wraps a blocking unbounded queue
  with `put`/`send` and `take`/`recv`; native `RastaAtomic` (`atomic(initial)`) wraps an
  atomic integer with `get`, `incrementAndGet`, and `addAndGet`. Both are handled directly by
  `FieldNode` method lookup and used by the dread message/cluster benchmarks.
- Union declaration, pattern matching, reflection, Java FFI, `?`, and `!` are live.
  Anonymous union type annotations, `is` narrowing, and static checking of error/pattern
  exhaustiveness are spec/design.

## rasta-lsp

- `LspTransport`: Content-Length JSON-RPC framing, UTF-8, Gson `serializeNulls`.
- `RastaLspServer`: message loop, docs map, initialize/shutdown/exit, didOpen/didChange/didClose,
  completion, hover, semanticTokens/full, publishDiagnostics.
- `RastaDiagnostics`: syntax and static type diagnostics over the module graph via
  `RastaModules.checkSource`, converting `RastaSyntaxException` spans to LSP ranges.
- `RastaDefinitions`: token/module-graph symbol definitions for `textDocument/definition`.
- Editor integrations: VS Code (LSP + DAP), IntelliJ IDEA (platform LSP + platform DAP),
  and asdf release installs.
- VS Code registers completion, hover, definition, semantic tokens, and the debug
  adapter descriptor for `jah debug`.
- `RastaSemanticTokens`: stateless scanner for comments, strings, numbers, keywords, names,
  operators, booleans; LSP delta encoding in server.
- `RastaLspFeatures`: live keyword/builtin/identifier completion with prefix filter; hover docs.
- `jah serve` delegates to `RastaLspServer.run(System.in, System.out, err)`.

## rasta-vscode

- `rasta-vscode/extension.js`: VS Code extension with a small JSON-RPC LSP client.
  Spawns `jah serve` (setting `rasta.languageServer.command` and `args`), initializes LSP,
  forwards open/change/close, publishes syntax and type diagnostics, registers completion,
  hover, semantic-tokens, and Run CodeLens/editor-title actions for files with
  `fn main()`, and requires KDL extension `kdl-org.kdl` version `2.1.3`.
- `package.json`: language `rasta` for `.rasta`, KDL association for `Jahfile` and
  `Jahfile.kdl`, TextMate grammar fallback, semantic token scope mapping, Run command and
  menus, LSP settings, KDL dependency, activation on Rasta files and `Jahfile`.
- `language-configuration.json`, `syntaxes/rasta.tmLanguage.json`: editor fallback coloring
  and comment/bracket behavior.
- Packaged as a standard `.vsix` by `scripts/package_vsix.py`; included in release assets and platform archives.
- IntelliJ plugin: `rasta-intellij/` (built by `scripts/build_intellij.py`) uses platform LSP
  (`com.intellij.platform.lsp.api`) and DAP (`com.intellij.platform.dap`) APIs. It provides
  a language/file type, lexer/highlighter/commenter, LSP server descriptor, run
  configuration/actions, DAP provider/descriptor, breakpoint types, and settings. Source
  variants support both 2024.3 and 2026.2+ DAP launch APIs.
- asdf plugin: `asdf-rasta/bin/{list-all,latest-stable,download,install}` resolves releases,
  verifies `SHA256SUMS`, and installs official platform archives; packaged by
  `scripts/package_asdf.py`.
- `scripts/install.sh`, `scripts/install.ps1`, `scripts/install-dev.sh`, and
  `scripts/install-dev.ps1`: versioned release
  installers and the local `dev` deploy script. Installs live under
  `~/.rsdk/tools/rasta/<version>` with `current`/`default` links for rsdk toolchain
  visibility.

## jah

- `rasta.jah.kdl`: hand-rolled KDL subset parser (comments, strings, numbers, bools, args,
  props, children) for `Jahfile`.
- `JahProject`: maps KDL tree to project metadata + deps + props; version via `GitVersion`
  when omitted. Used by `jah run/check`.
- `rasta.jah.maven.KdlModelParser implements org.apache.maven.api.spi.ModelParser`:
  Maven 4 SPI. Registered via `META-INF/services/org.apache.maven.api.spi.ModelParser`,
  `META-INF/sisu/javax.inject.Named`, and Maven 4 DI index
  `META-INF/maven/org.apache.maven.api.di.Inject`.
- `jah build`: bundles Maven 4 `conf/maven-system.properties`, creates temp `maven.home`,
  calls `new MavenCling().run(args, System.in, out, err, true)`. `-B` batch. Passes goals
  through. Needs `.mvn/` dir as Maven 4 root marker (`jah new` makes it).
- Fat jars: shade plugin, `Multi-Release: true`, services/sisu/DI resources appended.
  `polyglotimpl.DisableClassPathIsolation=true` in CLI mains because shaded jar drops
  `module-info` (class-path isolation sniffs modules). Fixed names via `finalName`.

## Versionless

- Root + module POMs version `0.0.0-SNAPSHOT` placeholder.
- `me.qoomon:maven-git-versioning-extension` 9.12.3 in `.mvn/extensions.xml`.
- Config `.mvn/maven-git-versioning-extension.xml`: tag `vX.Y.Z` → `X.Y.Z`;
  branch/rev → `${commit.short}${dirty.snapshot}`. No git → untouched placeholder.
- Artifact names fixed: `rasta-cli/target/rasta.jar`, `jah/target/jah.jar`,
  `rastac/target/rastac.jar`, `rasta-lsp/target/rasta-lsp.jar`,
  `rasta-lang/target/rasta-lang.jar`.
- Native Image builds use the unshaded runtime classpath, initialize the generated Truffle
  language provider at build time, and carry reachability metadata under each module's
  `META-INF/native-image/` for Java FFI/Rust FFM and embedded Maven 4. Host-platform
  executables (`rasta`, `jah`, `rastac`, `rasta-lsp`) land in
  `build/native/<os>-<arch>/bin/`; native `rasta` starts in a few milliseconds.
- `rasta-cli` is the primary interpreter CLI (`rasta.cli.RastaCli`) with direct file run,
  `run`, `check`, `test`, `eval`, and `version`; `rastac` stays the compiler front end.

## Known bootstrap gaps (ordered)

1. HM inference/checker is live with annotations, let-polymorphism, unions/`is` narrowing,
   generics, traits/interfaces, error flow, foreign-call error unions, and located
   diagnostics. Design: [types.md](types.md), [inference.md](inference.md).
2. Traits/interfaces and `give` are live for non-generic target types across modules;
   generic `give` targets and bytecode monomorphization remain ahead. [traits.md](traits.md).
3. `ref T` cells are live (`ref expr`, `.get()`, `.set()`); see [types.md](types.md).
4. Static pattern exhaustiveness/unreachable-arm checks and anonymous-union `is` narrowing
   are live; open subjects retain runtime matching. [patterns.md](patterns.md).
6. Graal partial-evaluation and polymorphic cache tuning for deeper frameless closure
   capture and dynamic call-site workloads.
7. No bytecode generation; `rastac` front-end only. The JVM backend lowers declared unions
   to sealed interfaces with one record per variant; bootstrap uses `RastaUnionValue`.
8. Lists, maps, and sets live in `std.collections`; destructuring beyond match patterns
   remains ahead. Recursion, loops, modules, bitsets, and standard library v0 work.
9. Closures shared across dreads can mutate captured `mut`; direct spawn assignments
   are snapshot-isolated. Share values across tasks.
10. KDL subset: no raw strings, no slashdash, no field type checking yet.
11. Java FFI is public-API reflection without varargs or private/protected access; static
    error unions/`?` typing is live for literal `javaClass(...)` handles.
