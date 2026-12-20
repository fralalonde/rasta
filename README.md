# RASTA

Rasta is a language for the [JVM](https://en.wikipedia.org/wiki/Java_virtual_machine)
built on [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/).
It is designed around clear values, strong type inference, and
[structured concurrency](https://en.wikipedia.org/wiki/Structured_concurrency). The
toolchain carries a [Rastafari](https://en.wikipedia.org/wiki/Rastafari) accent. Blunt.
One love.

```rasta
fn main() {
    let answer = 40 + 2;
    print("answer = " + answer);
}
```

## Language sketch

Rasta keeps syntax regular and readable. Functions use `fn`, immutable bindings use
`let`, and mutable bindings use `mut`. Values are present by default, absence is the unit
value `()`, and errors travel as values.

```rasta
enum Tide { Low, Slack, High }

struct Window { tide: Tide, height: Int }

fn tideName(t) {
    if t == Low { "low" }
    else if t == Slack { "slack" }
    else { "high" }
}

fn main() {
    let w = Window { tide: Slack, height: 3 };
    print(w);
    print("next: " + tideName(succ(w.tide)));
}
```

- **Bindings and functions.** `let` binds a value for good; `mut` allows reassignment.
  `fn` defines named functions and lambdas. Closures, recursion, and early `return` work
  naturally.
- **Loops and iteration.** `while` and `for` support `break` and `continue`; `for` iterates
  tuples directly and uses a trait/interface `next(self) -> T | ()` protocol for custom
  iterators.
- **Modules.** Each `.rasta` file is a module. Explicit `use module.item` imports expose
  `pub` declarations, library modules initialize before importers, and bundled `std`
  modules ship with the toolchain.
- **Bitsets.** `bitset of Tide` and `bitset of 0..63` provide compact ordinal bit masks with
  `[elements]` literals, `in`/`|`/`&`/`-`, iteration, and companion union tag enum bridging.
- **Errors as values.** `Err<E>` carries an expected failure inside an anonymous union
  such as `T | Err<IOException | ParseError>`. `panic("reason")` unwinds a broken
  invariant straight to the current thread or dread's default panic handler.
  [Java](https://en.wikipedia.org/wiki/Java_%28programming_language%29) methods declare their
  [checked exceptions](https://docs.oracle.com/javase/tutorial/essential/exceptions/index.html)
  in `Err<...>` unions;
  [RuntimeExceptions](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/RuntimeException.html)
  panic by default, and appending `?` to a foreign call adds `RuntimeException` to that
  call's error union. Full rules live in [doc/errors.md](doc/errors.md).
- **Dreads for concurrency.** `dread { spawn { ... } }` runs child tasks on
  [JVM virtual threads](https://openjdk.org/jeps/444) and joins every child before the
  scope returns. Panics and errors travel with the group, so scope lifetimes stay clean.
- **Type inference.** [Hindley-Milner inference](https://en.wikipedia.org/wiki/Hindley%E2%80%93Milner_type_system)
  gives functions principal types, with optional annotations for parameters, returns,
  bindings, structs, and unions. Enums, tuples, structs, anonymous unions such as
  `Int | Text`, `is` narrowing, and located compile-time diagnostics with expected and
  actual types are live. Trait/interface contracts and explicit `ref T` cells are live.
- **Unit and absence.** The unit value is `()`. Blocks, functions, and missing `else`
  branches produce `()` when they finish quietly. Expected failures use `Err`, keeping
  error paths visible in types.
- **Enums, tuples, structs.** Enums are closed, ordered, first-class values with `ord`,
  `succ`, `pred`, comparison, and printing. Tuples are `(a, b, c)` with `.0`, `.1`
  access. Structs are named field records built with `Point { x: 1, y: 2 }`. All three
  compare structurally and give clear panics for bad access.
- **Declared unions.** `union Shape { Point, Circle(Float), Rect(Float, Float) }` declares
  a nominal tagged union with unit and payload variants. Variants construct through the
  union name (`Shape.Point`, `Shape.Circle(1.5)`). Every union carries a companion ordered
  tag enum `Name.Tag`, and `discriminant(value)` bridges the value to that enum. The JVM
  lowering uses [sealed interfaces](https://openjdk.org/jeps/409) with one
  [record](https://openjdk.org/jeps/395) per variant.
- **Pattern matching.** `match value { pattern if guard => result, _ => fallback }` is an
  expression. Patterns cover literals, wildcards, bindings, enum paths, declared union
  variants with payload destructuring, `Err(p)`, tuples, and struct fields.
- **Postfix method notation.** Methods read left to right: `shape.discriminant()`,
  `shape.kind()`, `"love".len()`, `tide.succ()`. Every function can be called postfix,
  with the receiver as its first argument.
- **Runtime reflection.** `value.reflect()` returns a metadata record with `kind`, `name`,
  `arity`, field names/types, and variant names/arities/types. It covers Rasta values,
  type handles, and foreign wrappers, and uses the same descriptor model planned for
  compile-time reflection in compiler plugins.
- **Rust FFI.** `rustLibrary("examples/rust-ffi/native")` loads a real Rust `cdylib` over an
  explicit C ABI v1: boundary primitives/text, owned opaque handles with `.release()`,
  recoverable `Err`, and Rust panics mapped to Rasta panics. `Jahfile` `native { rust ... }`
  entries build through `jah build` and cargo. The initial bridge and its plan stay in
  place for offline review and are parked while local actors take priority. See
  [rust-ffi.md](doc/rust-ffi.md).
- **Java FFI.** `javaClass("java.lang.StringBuilder").new("one")` opens a Java class handle;
  constructors, static methods, fields, and instance methods use postfix calls.
  [Java reflection](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/package-summary.html)
  powers the bridge. Checked Java exceptions become `Err` values, RuntimeExceptions panic,
  `?` catches RuntimeExceptions into `Err`, and `!` unwraps a union or panics on its error
  payload. Java null maps to `()`.
- **Values and references.** Values are inline by default; explicit `ref T` cells
  (`ref expr`, `.get()`, `.set(value)`) provide identity sharing across closures, functions,
  and dread snapshots with invariant typing. Absence is the unit value `()`, an ordinary
  value with its own type.
- **The toolchain.** `rasta` is the primary interpreter command (`rasta file.rasta`,
  `rasta check`, `rasta test`, `rasta eval`), packaged as a native executable in releases.
  `jah` is the build tool. A [KDL](https://kdl.dev/) `Jahfile` describes a project,
  `jah run` runs the app, and `jah build` embeds [Maven 4](https://maven.apache.org/)
  internally. `jah serve` starts the `rasta-lsp`
  [language server](https://microsoft.github.io/language-server-protocol/) with
  diagnostics, syntax coloring, completion, hover, and definition navigation. `rastac`
  is the compiler front end (`check`/`run`; JVM bytecode backend later). The
  [VS Code](https://code.visualstudio.com/) extension in `rasta-vscode/` and the native
  IntelliJ plugin in `rasta-intellij/` connect editors to `jah serve` and `jah debug`.
  The `asdf-rasta/` plugin installs official release archives through asdf.

## Lore

Rasta is built in respect and honor of [Rastafari](https://en.wikipedia.org/wiki/Rastafari)
heritage and the people who keep it alive.

The lexicon is borrowed with care. The people, sacred figures, and icons behind it are
honored in their own right, and Rasta creates its own characters and imagery for a
language of its own.

Rasta is for building free tools. It fights oppression and breaks the colonial
architecture of software: lock-in, surveillance, extraction, and gatekeeping. Zion is a
free commons. Babylon is a cage with a license. Build for Zion. Bruck Babylon.

Rasta has been reasoned over for years. The tooling finally caught up, and the work
continues with care. Blunt and serious.

## Installation

### Latest release

Linux and macOS:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh
```

Windows PowerShell:

```powershell
irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1 | iex
```

The installer downloads the latest release for your platform, verifies
[SHA256SUMS](https://en.wikipedia.org/wiki/SHA-2), installs it into its own version
directory under `~/.rsdk/tools/rasta/<version>`, updates the `current` link, and adds the
stable `current/bin` directory to your shell (`bash`, `zsh`, `fish`, `nushell`, or
[PowerShell](https://learn.microsoft.com/en-us/powershell/) profile). Re-running an
installer for an existing version replaces that version's files; other installed versions
remain side by side. The versioned layout matches
[rsdk](https://github.com/fralalonde/rsdk) toolchain directories, so
`rsdk installed rasta`, `rsdk use rasta <version>`, and `rsdk default rasta <version>` see
each Rasta version alongside other tools.

Install a specific release or choose how to configure your shell:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --version v0.0.5
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --no-modify-shell
```

PowerShell supports the same options:

```powershell
& ([scriptblock]::Create((irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1))) -Version v0.0.5
```

Installed versions live below `${RASTA_HOME:-${RSDK_HOME:-$HOME/.rsdk}/tools/rasta}`.
`~/.local/share/rasta-<version>-<os>-<arch>` also points at the same versioned
directory for compatibility with the manual archive layout.

### Local development install

From the repository root, build the working tree and deploy it as the dedicated
`dev` version beside regular release installs:

```sh
./scripts/install-dev.sh
```

On Windows PowerShell:

```powershell
./scripts/install-dev.ps1
```

This builds the native executables, packages the working tree, replaces the existing
`dev` version directory, refreshes `current`, and appears as `rasta dev` through the
toolchain manager alongside tagged versions. Use `--skip-build` to reuse existing
Maven/native artifacts, or `--no-activate` to keep `current` on its present version.

### Release archives

Every [GitHub Release](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
attaches one versioned `.zip` archive per platform, built by the release pipeline from
[GraalVM Native Image](https://www.graalvm.org/latest/reference-manual/native-image/)
executables:

| Archive | Contents |
|---|---|
| `rasta-<version>-<os>-<arch>.zip` | Native `bin/rasta`, `bin/jah`, `bin/rastac`, and `bin/rasta-lsp` (`.exe` on Windows), `lib/*.jar`, docs, examples with Rust FFI sources and host cdylib, `rasta-vscode-<X.Y.Z>.vsix`, `rasta-vscode/` extension sources, `asdf-rasta/`, `README.md`, `Jahfile`, and `VERSION`; the Linux archive also embeds `rasta-intellij-<X.Y.Z>.zip` |
| `install.sh` / `install.ps1` | Release installers for POSIX shells and Windows PowerShell |
| `rasta-vscode-<X.Y.Z>.vsix` | Standard [VS Code](https://code.visualstudio.com/) extension package with LSP features and DAP debugging, installable with `code --install-extension` |
| `rasta-intellij-<X.Y.Z>.zip` | IntelliJ IDEA plugin with syntax, LSP diagnostics/completion/hover/definition/semantic tokens, Run action, and native DAP debugging |
| `asdf-rasta-<X.Y.Z>.zip` | asdf plugin scripts for installing official Rasta releases |
| `SHA256SUMS` | [SHA-256](https://en.wikipedia.org/wiki/SHA-2) checksums for every platform archive and editor/tooling package |

Platform labels use the operating system and architecture, such as `linux-x86_64`,
`macos-arm64`, and `windows-x86_64`. Snapshot archives replace `+` in the version with
`-` for the filename. The `VERSION` file inside each archive records the full version.
Verify downloads with:

```sh
sha256sum -c SHA256SUMS
```

### From source

Requirements: [JDK 25](https://openjdk.org/projects/jdk/25/) or newer and
[Maven](https://maven.apache.org/) 3.9 or newer. Native executable builds use
[GraalVM](https://www.graalvm.org/) with
[`native-image`](https://www.graalvm.org/latest/reference-manual/native-image/), installed
through [rsdk](https://github.com/fralalonde/rsdk):

```sh
rsdk install java 25.0.5.1-graal
rsdk default java 25.0.5.1-graal
```

The bootstrap build creates every module, jar, and launcher:

```sh
git clone https://github.com/fralalonde/rasta.git
cd rasta
mvn -q package
```

The Maven build writes fixed-name jars under each module's `target/` directory. The
launchers in `bin/` find those jars relative to the checkout:

```sh
bin/rasta version
bin/jah version
bin/rastac version
```

To use `rasta`, `jah`, and `rastac` from any directory, add the checkout's `bin/` directory
to your `PATH`:

```sh
export PATH="/absolute/path/to/rasta/bin:$PATH"
```

Put that line in your shell profile (`~/.bashrc`, `~/.zshrc`, or equivalent) to keep it
across sessions. Verify with:

```sh
rasta version
jah version
rastac version
```

Build native executables for the current platform after the bootstrap build:

```sh
python3 scripts/build_native.py
python3 scripts/smoke_native.py
```

`scripts/build_native.py` resolves GraalVM from `GRAALVM_HOME`, the Java selected by
`rsdk`, `JAVA_HOME`, or `native-image` on `PATH`. Local builds target the host operating
system and architecture, writing `rasta`, `jah`, `rastac`, and `rasta-lsp` under
`build/native/<os>-<arch>/bin/`. The `bin/rasta`, `bin/jah`, and `bin/rastac` launchers
prefer a built native executable automatically for fast startup (native `rasta file.rasta`
starts in about 2-4 ms versus about 0.4-0.55 s through the JVM fallback); set
`RASTA_USE_JVM=1` to force the JVM launcher and pass JVM options through
`RASTA_JAVA_OPTS` or `JAVA`. Package the local platform archive into `dist/` with:

```sh
python3 scripts/package_dist.py vX.Y.Z dist
```

[CI](https://docs.github.com/en/actions) builds the Linux archive in a container and
splits macOS and Windows builds across their native runners, then publishes one versioned
zip per platform with shared `SHA256SUMS`. See [doc/release.md](doc/release.md) for
pipeline details.

### VS Code extension

The `rasta-vscode/` module is a [VS Code](https://code.visualstudio.com/) extension that
starts `jah serve` and speaks [LSP](https://microsoft.github.io/language-server-protocol/)
with the editor. It requires the [KDL extension](https://marketplace.visualstudio.com/items?itemName=kdl-org.kdl)
`kdl-org.kdl` 2.1.3, registers `Jahfile` as [KDL](https://kdl.dev/), provides syntax and
type diagnostics on open and change, semantic-token syntax coloring, completion, hover
documentation, and language configuration, and suggests a Run action on Rasta files with a
`fn main()` method.

Every [GitHub Release](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
attaches `rasta-vscode-<X.Y.Z>.vsix`, and each platform archive contains the same package.
The extension provides syntax and type diagnostics, semantic tokens, completion, hover,
Ctrl-click definition, a Run action, and DAP debugging through `jah debug` with source
breakpoints across modules, stepping, locals, captured closure state, expression
evaluation, and panic/`Err` stops. First install `jah` on your `PATH` as shown above. Then
install the extension with the standard VS Code command:

```sh
code --install-extension rasta-vscode-X.Y.Z.vsix
```

After extracting a platform archive, install from the copy inside it:

```sh
code --install-extension ~/.rsdk/tools/rasta/vX.Y.Z/rasta-vscode-X.Y.Z.vsix
```

The [VS Code Command Palette](https://code.visualstudio.com/docs/getstarted/userinterface#_command-palette)
also offers Extensions: Install from VSIX... for the same package. To build a local
extension package from the repository root and install it:

```sh
python3 scripts/package_vsix.py vX.Y.Z dist
code --install-extension dist/rasta-vscode-X.Y.Z.vsix
```

The extension packages directly from the folder with its own
[JSON-RPC](https://www.jsonrpc.org/) LSP client. If `jah` lives outside your `PATH`, point
the extension at it in VS Code settings:

```json
{
  "rasta.languageServer.command": "/absolute/path/to/rasta/bin/jah",
  "rasta.languageServer.args": ["serve"]
}
```

For extension development, open `rasta-vscode/` in VS Code and press F5 to launch an
[Extension Development Host](https://code.visualstudio.com/api/get-started/your-first-extension),
then open a `.rasta` file or a folder containing a `Jahfile`. More detail lives in
[rasta-vscode/README.md](rasta-vscode/README.md).

### IntelliJ IDEA plugin

`rasta-intellij/` packages the native IntelliJ IDEA Ultimate plugin with the platform LSP and DAP APIs.
It provides `.rasta` syntax highlighting and comments, LSP diagnostics, completion, hover,
Ctrl-click definition, semantic tokens, a Run Rasta File action and Run configuration, and
DAP debugging with breakpoints, stepping, stack frames, locals, evaluation, and panic/`Err`
filters. Settings under **Settings | Tools | Rasta** configure `jah` commands and stop
defaults. Download `rasta-intellij-<X.Y.Z>.zip` from a release or build locally:

```sh
python3 scripts/build_intellij.py vX.Y.Z dist
```

Install the zip with **Settings | Plugins | Install Plugin from Disk...**. See
[rasta-intellij/README.md](rasta-intellij/README.md).

### asdf

`asdf-rasta/` is an asdf plugin package for official Rasta releases. Install it from a
checkout or from the release asset and manage Rasta versions with asdf:

```sh
sh scripts/install_asdf_plugin.sh
asdf list all rasta
asdf install rasta latest
asdf global rasta X.Y.Z
jah version
```

Release assets include `asdf-rasta-<X.Y.Z>.zip`; unpack it into your asdf plugin directory
or use `scripts/install_asdf_plugin.sh`.

## Quick start

Explore the tools after the build:

```sh
rasta examples/hello.rasta           # run a source file directly
rasta check examples/hello.rasta     # parse and type check
rasta eval 'print(6 * 7)'            # evaluate source text
jah run                              # run the Jahfile entry in the current directory
jah run examples/roots.rasta         # run a source file through jah
rastac check examples/hello.rasta    # compiler front-end check
jah new myapp                        # create a KDL project
rasta run myapp                      # run the new project entry
(cd myapp && jah build validate)  # validate through embedded Maven 4
jah serve                            # start the LSP server on stdin/stdout
jah release patch                    # prepare a semantic release (prompts before push)
```

Inside a Rasta project directory:

```sh
rasta run                # run the Jahfile entry with the interpreter
rasta check              # parse and type check the entry
rasta test               # run tests
jah run                  # run the Jahfile entry
jah check                # parse the entry
jah build                # run embedded Maven 4 on the KDL model
jah build validate       # pass Maven goals and arguments through
jah serve                # start diagnostics, coloring, completion, hover
jah release version      # semantic version from local git tags
jah release patch --push # commit/push branch, version tag, and follow CI
```

On its first plugin-using build, `jah build` can fetch Maven plugins from
[Maven Central](https://central.sonatype.com/). `jah build validate` is quick and uses the
embedded model directly.

## Toolchain layout

| Module | Purpose | Artifact |
|---|---|---|
| `rasta-lang/` | [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/) language engine | `rasta-lang/target/rasta-lang.jar`, native metadata |
| `rasta-cli/` | Primary `rasta` interpreter CLI | `rasta-cli/target/rasta.jar`, native `rasta` executable |
| `rasta-lsp/` | Language server for `jah serve` | `rasta-lsp/target/rasta-lsp.jar`, native `rasta-lsp` executable |
| `rasta-vscode/` | VS Code extension using the LSP server and DAP debugger | packaged `.vsix`, archive support files |
| `rasta-intellij/` | IntelliJ IDEA plugin using platform LSP and DAP APIs | packaged `.zip`, archive support files |
| `asdf-rasta/` | asdf plugin for installing Rasta releases | packaged `asdf-rasta-<version>.zip`, archive support files |
| `rastac/` | Compiler front-end CLI (`check`/`run`; bytecode backend later) | `rastac/target/rastac.jar`, native `rastac` executable |
| `jah/` | Build tool CLI | `jah/target/jah.jar`, native `jah` executable |
| `examples/` | Runnable programs, from small to substantial | — |
| `doc/` | Reference and design notes | — |

Jars are versionless and keep stable filenames. Native executable builds use
[GraalVM Native Image](https://www.graalvm.org/latest/reference-manual/native-image/) and
write versioned tools to `build/native/<os>-<arch>/bin/`; release archives bundle those
executables with library jars, support files, docs, examples, and VS Code extension
sources. Version comes from [git tags](https://git-scm.com/book/en/v2/Git-Basics-Tagging)
through
[qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension):

- A tag `vX.Y.Z` produces release version `X.Y.Z`.
- Other commits use the short commit id, with `-SNAPSHOT` on a dirty tree.
- A repository before its first commit uses `0.0.0-SNAPSHOT`.

Releases happen by tagging, so POM files stay untouched. The bootstrap step uses
[Maven 3](https://maven.apache.org/). `jah` embeds [Maven 4](https://maven.apache.org/)
([MavenCling](https://github.com/apache/maven)) and reads KDL `Jahfile` through a Maven
4 `ModelParser` [SPI](https://en.wikipedia.org/wiki/Service_provider_interface) extension.
Maven 3 builds jah, and jah builds Rasta applications.

## Current build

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
  module-graph checking through `jah`, `rastac`, and LSP.
- Enum/range bitsets with compact word masks, membership/bitwise operations, iteration,
  display, and companion union tag enum bridging.
- Standard library v0 modules: `std.core`, `std.math`, `std.collections` (`List`, `Map`,
  `Set`), `std.text`, `std.io`, `std.fs`, `std.os`, `std.time`, `std.sync`, and
  `std.test`.
- Native Text methods (`trim`, `upper`, `lower`, `contains`, `startsWith`, `endsWith`,
  `replace`, `substring`, `indexOf`, `repeat`) and stdin/environment/write builtins.
- `jah test` discovery and execution for `tests/**/*.rasta`, `*_test.rasta`, or explicit
  test files with per-file status markers and `irie` summaries.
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
- `jah` with KDL `Jahfile`, embedded Maven 4, `ModelParser` SPI, and `run`, `check`, `new`,
  `build`, `serve`, and `release` (`major`/`minor`/`patch`, `version`, `list`, `ci` stages,
  prompts, stable annotated tags, atomic CI publication, and the release plan).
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
- Rust native FFI v1 with explicit boundary values, owned opaque handles, recoverable
  `Err`, panic mapping, a real example cdylib, `Jahfile` `native { rust ... }` cargo build
  integration, and archive packaging, kept in the tree and parked for offline review.
- `jah debug` DAP debugger with source breakpoints across modules, stepping, stack frames,
  locals including captured closures, expression evaluation, and panic/`Err` filters,
  connected to both VS Code and IntelliJ IDEA.
- Standard-library examples for every module under `examples/stdlib/` and Ctrl-click
  definition navigation in the LSP server.
- `rasta` interpreter command: direct file run, `run`, `check`, `test`, `eval`, `version`,
  packaged as a native executable with millisecond startup alongside `jah` and `rastac`.
- `rastac check` and `rastac run`.
- [GitHub Actions](https://docs.github.com/en/actions) CI covering the Maven build, tests,
  example runs, extension syntax check, native executable builds on Linux, macOS, and
  Windows, native smoke tests, and a fresh `jah new` project through `jah build validate`.
- `mvn test` runs the full suite.

## Next steps

The living plan is [doc/roadmap.md](doc/roadmap.md). Immediate sequence:

1. Local actors and supervision, with typed actor references, mailboxes, supervision
   trees, and deterministic tests.
2. Distribution and versioned modules with hot swap.
3. Alongside core work: [partial evaluation](https://en.wikipedia.org/wiki/Partial_evaluation)
   tuning, feeding static types into lowered nodes,
   [JVM bytecode](https://en.wikipedia.org/wiki/Java_bytecode) backend and `jah
   test`/dependency management. Rust FFI follow-up waits on the offline review.

## Docs

- [Language](doc/language.md) · [Grammar](doc/grammar.md) · [Types](doc/types.md) · [Glossary](doc/glossary.md)
- [Roadmap](doc/roadmap.md) · [Modules](doc/modules.md) · [Standard library](doc/stdlib.md) · [Debugger](doc/debugger.md)
- [Errors](doc/errors.md) · [Dreads](doc/dreads.md) · [Patterns](doc/patterns.md)
- [Enums](doc/enums.md) · [Unions](doc/unions.md) · [Traits and interfaces](doc/traits.md)
- [Reflection](doc/reflection.md) · [Java FFI](doc/ffi.md) · [Rust FFI](doc/rust-ffi.md) · [Inference](doc/inference.md)
- [`rasta`](doc/rasta.md) · [jah](doc/jah.md) · [Release](doc/release.md) · [LSP](doc/lsp.md) · [Engine](doc/engine.md)
- [Performance](doc/performance.md)

## One love

Rasta values present data, clear errors, joined dreads, and honest tools. Build for
Zion. Irie.
