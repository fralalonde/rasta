# Engine

What runs today. Blunt.

## Stack

- JDK 25 target (release 21 bytecode for libs; built/tested on JDK 25)
- GraalVM Truffle `truffle-api` 25.0.5.1 (DSL processor for language registration)
- `org.graalvm.polyglot.Context` host embed. Plain shaded jars for CLIs.
- Maven 4.0.0-rc-7 inside `jah` (embedded via `MavenCling`)
- Gson 2.14.0 for LSP framing/JSON
- JUnit 5 for engine tests
- GitHub Actions CI: `mvn -B -ntp verify`, example smoke runs, extension syntax check,
  `jah new` smoke

## rasta-lang

```
RastaLanguage (@TruffleLanguage.Registration)
  parse(ParsingRequest) -> Lexer -> Parser -> BlockNode AST
  returns RastaRootNode.getCallTarget()
RastaRootNode
  Env + Builtins.install + program.evalIn(env) + auto-call zero-arg main()
  result crosses polyglot edge via RastaValues.toInterop (Unit = TruffleObject marker)
```

- AST nodes live in `rasta.lang.nodes`, extend Truffle `Node`, carry `@Child`/`@Children`.
- Evaluation is a **bootstrap tree-walk** over lexical `Env` maps, not Truffle frames yet.
  Nodes are stateless, safe enough for dread child execution.
- `RastaFunction` = closure (`params`, `BlockNode`, captured `Env`) or builtin lambda.
  Calls catch internal `ReturnSignal` (not a language error).
- Syntax: `fn`, `let`, `mut`; unit literal `()`; enum/struct/union/tuple support; `match`
  expressions with guards, bindings, literal/tuple/struct/union/enum/`Err` patterns.
- Uniform postfix methods: `FieldNode` resolves fields first, then binds a global
  function/builtin as a method with the receiver prepended (`shape.kind()` ->
  `kind(shape)`).
- Errors: `RastaPanic extends AbstractTruffleException` carries panic messages;
  `panic(msg)` builtin throws it. `Err(value)` builtin returns `RastaErr` with `.value`.
  Runtime mistakes (type, arity, unbound, divide by zero, bad field/index) also throw
  `RastaPanic`. Postfix `!` (`UnwrapNode`) returns success values and turns `Err` payloads
  (including Java exceptions) into `RastaPanic`. Postfix `?` (`QuestionNode`) catches
  `RastaJavaRuntime` from foreign calls and returns `RastaErr(RastaJavaObject(throwable))`.
  Panics are delivered to the caller or thread handler; CLI prints `panic: ...`.
- `RastaSyntaxException` carries source/line/column/reason; CLI formats `file:line:col: reason`,
  LSP converts to diagnostics; CLI prints `error: ...` for syntax.
- Enums: `RastaEnumType` + `RastaEnumValue`; parser `enum Name { ... }`; variants bound in env
  and qualified via `FieldNode`; `ord`/`succ`/`pred` builtins; same-type ordinal compare.
- Tuples: `RastaTuple`, `TupleNode`; `.0`/`.1` via `FieldNode`; float-token split handles `.0.1`.
- Structs: `RastaStructType`, `RastaStructValue`, `StructDeclNode`, `StructLitNode`; field
  types parsed as token strings for now; runtime checks field names exact.
- Declared unions: `UnionDeclNode` declares `RastaUnionType`; variants are `RastaUnionVariant`
  with ordinal and payload type strings. Runtime values use a Java sealed interface
  `RastaUnionValue permits RastaUnionUnit, RastaUnionTuple` (bootstrap mirror of lowering a
  declared union to a sealed interface with one record per variant). Field access on a union
  type yields unit values or constructor functions (`Shape.Point`, `Shape.Circle(1.5)`).
  `discriminant(value)` builtin returns `RastaEnumValue` of companion `Name.Tag` enum; union
  values compare structurally and print `Shape.Circle(1.5)`.
- `DreadNode` snapshots env per spawn, runs `SpawnNode` on `Executors.newThreadPerTaskExecutor`
  with named virtual threads, waits all futures, unwraps panic from `ExecutionException`.
- Parser errors and panics are guest exceptions; CLI catches `PolyglotException` through
  `RastaErrors.format` and prints `error:` for syntax, `panic:` for runtime panics.
- Match expressions: `MatchNode` + `MatchArm` + `rasta.lang.patterns.RastaPattern`
  (wildcard, bind, literal, tuple, struct, path/constant, enum/union variant, `Err`).
  Bindings live immutably in the arm env; guards evaluate after binding.
- Reflection: `RastaReflection` record built by `reflect(value)`; exposes `kind`, `name`,
  `arity`, field and variant metadata as fields; `FieldNode` reads them. Covers Rasta
  values and type handles, tuples, `Err`, functions, reflection itself, and Java wrappers.
- Java FFI: `javaClass(name)` -> `RastaJavaClass`; class handles expose `.new` and static
  members, instances `RastaJavaObject` expose fields and instance methods. `JavaFfi` +
  `RastaJavaCallable` do dynamic overload resolution and value conversion. Checked Java
  exceptions return `RastaErr(RastaJavaObject(exception))`; RuntimeException throws
  `RastaJavaRuntime` (panic unless wrapped by `?`); Error panics; Java null maps to `()`.
- Union declaration, pattern matching, reflection, Java FFI, `?`, and `!` are live.
  Anonymous union type annotations, `is` narrowing, and static checking of error/pattern
  exhaustiveness are spec/design.

## rasta-lsp

- `LspTransport`: Content-Length JSON-RPC framing, UTF-8, Gson `serializeNulls`.
- `RastaLspServer`: message loop, docs map, initialize/shutdown/exit, didOpen/didChange/didClose,
  completion, hover, semanticTokens/full, publishDiagnostics.
- `RastaDiagnostics`: parse-only diagnostics from `RastaSyntaxException`.
- `RastaSemanticTokens`: stateless scanner for comments, strings, numbers, keywords, names,
  operators, booleans; LSP delta encoding in server.
- `RastaLspFeatures`: live keyword/builtin/identifier completion with prefix filter; hover docs.
- `jah serve` delegates to `RastaLspServer.run(System.in, System.out, err)`.

## rasta-vscode

- `rasta-vscode/extension.js`: zero-dependency VS Code extension with a small JSON-RPC
  LSP client. Spawns `jah serve` (setting `rasta.languageServer.command` and `args`),
  initializes LSP, forwards open/change/close, publishes parse diagnostics, registers
  completion, hover, and semantic-tokens providers.
- `package.json`: language `rasta` for `.rasta`, TextMate grammar fallback, semantic token
  scope mapping, LSP settings, activation on Rasta files and `Jahfile`.
- `language-configuration.json`, `syntaxes/rasta.tmLanguage.json`: editor fallback coloring
  and comment/bracket behavior.
- Packaged with `npx @vscode/vsce package`; no npm runtime dependencies.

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
- Artifact names fixed: `jah/target/jah.jar`, `rastac/target/rastac.jar`,
  `rasta-lsp/target/rasta-lsp.jar`, `rasta-lang/target/rasta-lang.jar`.

## Known bootstrap gaps (ordered)

1. HM inference/checker — runtime panics only for type/arity mistakes. Design:
   [types.md](types.md), [inference.md](inference.md).
2. Anonymous unions and `is` narrowing designed; parser reserves `is`. [unions.md](unions.md).
3. Traits/interfaces designed; parser reserves `trait`, `interface`, `give`. [traits.md](traits.md).
4. `ref` reserved for explicit reference types; see [types.md](types.md).
5. Static pattern exhaustiveness/unreachable-arm checks and anonymous-union `is` narrowing
   are spec; runtime matching and union payload destructuring are live.
6. Env maps instead of Truffle frames/DSL specializations; no PE/compilation yet.
7. No bytecode generation; `rastac` front-end only. The JVM backend lowers declared unions
   to sealed interfaces with one record per variant; bootstrap uses `RastaUnionValue`.
8. No lists/maps/loops/imports/destructuring; recursion works.
9. Closures shared across dreads can mutate captured `mut`; direct spawn assignments
   are snapshot-isolated. Share values across tasks.
10. KDL subset: no raw strings, no slashdash, no field type checking yet.
11. Java FFI is public-API reflection without varargs or private/protected access; static
    error unions/`?` typing wait for the HM checker.
