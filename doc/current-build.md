# Current build

Last updated: 2026-12-21

This page records the implemented state of the bootstrap v0 toolchain. The living plan
and sequencing stay in [roadmap.md](roadmap.md).

Bootstrap v0 is alive and tested:

- Lexer, recursive-descent parser, and clear `file:line:col` diagnostics.
- [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/)
  execution engine with lexical frame slots, direct call targets, inline call caches, and
  DSL specializations for arithmetic, calls, closures, pattern matching, and control flow.
- `let`, `mut`, assignment, shadowing, `fn`, lambdas, closures, recursion, `return`, and
  `while`/`for` loops with `break`/`continue`.
- Immutable loop-scoped `for` bindings, tuple element joins with `is`/`match` narrowing, and
  trait/interface iterator dispatch through `next(self) -> T | ()`.
- File-based modules with single and grouped `use` imports, private-by-default `pub`
  visibility, dependency-ordered initialization, qualified cross-module type/trait
  identities, import-cycle and visibility diagnostics, bundled `std` modules, and
  module-graph checking through `jah` and LSP.
- Enum/range bitsets with compact word masks, membership/bitwise operations, iteration,
  display, and companion union tag enum bridging.
- Standard library v0 modules: `std.core`, `std.math`, `std.collections` (`List`, `Map`,
  `Set`), `std.text`, `std.io`, `std.fs`, `std.os`, `std.time`, `std.sync`, and
  `std.test`.
- Native Text methods (`trim`, `upper`, `lower`, `contains`, `startsWith`, `endsWith`,
  `replace`, `substring`, `indexOf`, `repeat`) and stdin/environment/write builtins.
- `jah test` discovery and execution for `tests/**/*.rasta`, `*_test.rasta`, or explicit
  test files with per-file status markers and `irie` summaries.
- Host runtime built-ins: `Bytes` literals and operations, `BytesBuilder`, `Reader`/`Writer`
  streams, Java NIO `Path`/filesystem operations, `Command`/`Process` capture and pipes,
  script arguments/path/exit, JDK-backed SHA-256, raw DEFLATE/CRC32, and deterministic ZIP
  read/write helpers.
- Repository build, package, release, smoke, and benchmark scripts are written in Rasta
  (`scripts/*.rasta` with shared helpers in `scripts/lib/`, plus `bench/run_bench.rasta`)
  and carry executable `#!/usr/bin/env rasta` headers. Python scripts are removed.
- `jah format` formats Rasta sources with configurable indentation, width, newline, trailing
  newline, and blank-line limits; overrides come from per-module `.jahfmt`/`Jahfile`
  config and inline `// jahfmt:` directives (including `off`/`on`). Comments, literals,
  and shebangs are preserved, and formatting is idempotent.
- Release installs default to `~/.rasta/<version>` with `current`/`default` links; no
  version manager is required. `bin/rasta`, `bin/jah`, native/IntelliJ build scripts,
  and the benchmark runner use the JDK/GraalVM and Maven tools on `PATH` and fail with
  clear guidance when the JDK is missing, too old, or not GraalVM where JVMCI/native-image
  is required.
- Maven and IntelliJ plugin compilation promote javac lint warnings to errors
  (`-Xlint:all -Werror`, excluding unclaimed Truffle annotation processing warnings); only
  targeted unavoidable compatibility warnings are suppressed.
- Runnable standard-library examples for every bundled module under `examples/stdlib/`.
- LSP `textDocument/definition` plus VS Code definition provider support for Ctrl-click
  go-to-definition across locals, types, enum variants, and imported modules.
- DAP debugger via `jah debug` with source breakpoints across modules, step in/over/out,
  `stopOnEntry`, stack/scopes/variables, expression evaluation, panic and `Err` stops,
  and VS Code debug adapter integration.
- `if/else` expressions, arithmetic, comparisons, booleans, `Text`, tuples, structs, and enums.
- Unit `()` as the empty block value, missing-`else` result, and quiet return value.
- First-class enums with qualified access, `ord`, `succ`, `pred`, ordering, and display.
- Declared `union` tagged unions with unit and payload variants,
  [sealed-interface](https://openjdk.org/jeps/409) runtime representation, companion
  `Name.Tag` enums, and `discriminant(value)` bridge.
- Generic `struct` and `union` declarations with type parameters (`Option<T>`, `Box<T>`,
  recursive `List<T>`), inferred constructors, fields, and pattern payloads, arity checks,
  and instantiated coverage diagnostics.
- Trait contracts and generic bounds (`trait`, `give`, `fn f<T: Show + Measure>`), default
  trait method bodies, and interface value types with expected-boundary coercion,
  dynamic method dispatch, and `is` checks.
- Explicit `ref T` cells (`ref expr`, `.get()`, `.set(value)`) with invariant reference
  types, identity equality, closure sharing, and shared-handle dread snapshots.
- Structured runtime panics with source locations, call frames, and inspectable frame
  locals (`RastaPanic` plus interop members); CLI diagnostics print
  `at function (file:line:col)` frames.
- `try` error propagation, postfix `!` unwrap and `?` RuntimeException-catching call suffixes,
  and static checked-exception unions for known Java FFI calls.
- Pattern matching with guards, bindings, declaration patterns, tuples, structs, and `Err`,
  with closed-subject exhaustiveness and unreachable-arm diagnostics.
- [Hindley-Milner](https://en.wikipedia.org/wiki/Hindley%E2%80%93Milner_type_system)
  type inference and checking with optional annotations, let-polymorphism, numeric
  promotion, nominal enums/structs/unions, tuples, `Err`/`!`, anonymous unions, `is`
  narrowing, pattern typing, and helpful `file:line:col` expected/got diagnostics across
  `run`, `check`, and editor paths.
- Uniform postfix method calls for functions, builtins, enums, unions, and foreign values.
- Runtime reflection via `value.reflect()` for values, type handles, and foreign handles.
- Java FFI through `javaClass(...)` with constructors, fields, static/instance methods,
  overload resolution, checked-exception `Err`, RuntimeException panic, and `?`/`!`.
  The bridge uses the
  [Java Reflection API](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/package-summary.html).
- Tuples with indexed access and structs with validated field sets.
- Builtins: `print`, `len`, `ord`, `succ`, `pred`, `panic`, `Err`, `discriminant`, `reflect`,
  `channel`, `atomic`, and `javaClass`.
- Panic behavior for runtime defects; `Err(value)` values with payload field `.value`.
- Dreads with [virtual threads](https://openjdk.org/jeps/444), full joining, snapshot
  isolation, panic propagation, native `channel()` mailboxes, and `atomic()` counters.
- Java FFI with cached [method handles](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/invoke/MethodHandle.html)
  for hot calls and reflection fallback for caller-sensitive Java methods.
- `jah` with KDL `Jahfile`, embedded Maven 4, `ModelParser` SPI, and `run`, `check`, `test`,
  `new`, `build`, `serve`, `debug`, and `release` (`major`/`minor`/`patch`,
  `version`, `list`, `ci` stages, prompts, stable annotated tags, atomic CI publication,
  and the release plan).
- CI pipeline for releases: prepares versions, tests, builds native executables for Linux,
  macOS, and Windows in split jobs, packages one versioned `.zip` archive per platform
  with executables, support files, and libraries, publishes combined checksums and tags,
  and attaches the platform archives to
  [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases).
- [GraalVM](https://www.graalvm.org/)/[JVMCI](https://openjdk.org/jeps/243) benchmark suite
  with cold vs warm timings, start latency, compute workloads, and dread spawn, message
  passing, and cluster mailbox workloads (`bench/`).
- `rasta-lsp` with syntax and type diagnostics,
  [semantic tokens](https://microsoft.github.io/language-server-protocol/specifications/lsp/3.17/specification/#textDocument_semanticTokens),
  completion, and hover.
- `rasta-vscode` extension launching `jah serve` with syntax and type diagnostics,
  semantic tokens, completion, hover, definition navigation, syntax configuration,
  [KDL](https://kdl.dev/) `Jahfile` association, KDL dependency
  [`kdl-org.kdl`](https://marketplace.visualstudio.com/items?itemName=kdl-org.kdl) 2.1.3,
  a Run action for files with `fn main()`, and DAP debugging through `jah debug`.
- `rasta-intellij` plugin with syntax highlighting, comments, platform LSP diagnostics,
  completion, hover, definition, semantic tokens, Run configuration/action, and platform
  DAP debugging through `jah debug`.
- `asdf-rasta` plugin with version listing, latest-stable selection, checksum-verified
  download, and installation of official release archives.
- `jah debug` DAP debugger with source breakpoints across modules, stepping, stack frames,
  locals including captured closures, expression evaluation, and panic/`Err` filters,
  connected to both VS Code and IntelliJ IDEA.
- Standard-library examples for every module under `examples/stdlib/` and Ctrl-click
  definition navigation in the LSP server.
- `rasta` language interpreter: files, `-c`/`--command` source text, and a stdin REPL
  (prompt on a terminal, piped input supported), packaged as a native executable with
  millisecond startup alongside `jah` and `rasta-lsp`.
- [GitHub Actions](https://docs.github.com/en/actions) CI covering the Maven build, tests,
  example runs, extension syntax check, native executable builds on Linux, macOS, and
  Windows, native smoke tests, and a fresh `jah new` project through `jah build validate`.
- `mvn test` runs the full suite.

## Next steps

The living plan is [roadmap.md](roadmap.md). Immediate sequence:

1. Local actors and supervision, with typed actor references, mailboxes, supervision
   trees, and deterministic tests.
2. Distribution and versioned modules with hot swap.
3. Alongside core work: [partial evaluation](https://en.wikipedia.org/wiki/Partial_evaluation)
   tuning, feeding static types into lowered nodes,
   [JVM bytecode](https://en.wikipedia.org/wiki/Java_bytecode) backend and `jah
   test`/dependency management.
