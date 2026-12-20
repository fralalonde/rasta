# RASTA

Rasta is a language for the [JVM](https://en.wikipedia.org/wiki/Java_virtual_machine)
built on [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/).
It is designed around clear values, strong type inference, and
[structured concurrency](https://en.wikipedia.org/wiki/Structured_concurrency).

```rasta
fn main() {
    let answer = 40 + 2;
    print("answer = " + answer);
}
```

## Motivation

_Motivation text to be provided by the project author._

## The Rasta Handbook

The [Rasta Handbook](handbook/README.md) is the guided manual for the language and
toolchain. It covers the language from first principles, works through runnable examples,
and explains testing, tooling, and editor integration. The book sources live in
[`handbook/`](handbook/README.md) and use mdBook so the handbook can later be published
as a standalone site.

Start with the [Introduction](handbook/src/introduction.md) or the
[table of contents](handbook/src/SUMMARY.md).

## Installation

Install the latest release from
[GitHub Releases](https://github.com/fralalonde/rasta/releases/latest).

Linux and macOS:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh
```

Windows PowerShell:

```powershell
irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1 | iex
```

The installer downloads the latest published release for your platform, verifies
[SHA256SUMS](https://en.wikipedia.org/wiki/SHA-2), installs it under
`${RASTA_HOME:-${RSDK_HOME:-$HOME/.rsdk}/tools/rasta}/<version>`, updates the `current`
link, and adds the stable `current/bin` directory to your shell profile. The versioned
layout matches [rsdk](https://github.com/fralalonde/rsdk) toolchain directories, so
`rsdk installed rasta`, `rsdk use rasta <version>`, and `rsdk default rasta <version>`
see every Rasta release.

Install a specific release or leave your shell profile unchanged:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --version vX.Y.Z
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --no-modify-shell
```

PowerShell accepts the same options:

```powershell
& ([scriptblock]::Create((irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1))) -Version vX.Y.Z
```

Open a new shell, then verify the tools:

```sh
rasta version
jah version
rastac version
```

Versioning and `jah release` commands live in [doc/jah-release.md](doc/jah-release.md).
Release artifacts, archives, checksums, installers, and the CI pipeline live in
[doc/release.md](doc/release.md). The asdf plugin is documented in [doc/asdf.md](doc/asdf.md).
Building from source and local development installs live in [doc/build.md](doc/build.md).

## Quick start

```sh
rasta hello.rasta           # run a source file
rasta eval 'print(6 * 7)'   # evaluate source text
rasta check hello.rasta     # parse and type check
jah new myapp               # create a KDL project
cd myapp
jah run                     # run the project entry
rasta run                   # run the project entry with rasta
rasta test                  # run discovered tests
jah build validate          # validate through embedded Maven 4
jah serve                   # start the LSP server on stdin/stdout
```

`rasta` is the primary interpreter command. `jah` is the project and build tool. `rastac`
is the compiler front end, and `rasta-lsp` is the language server started by `jah serve`.
Native executables ship in release installs and start in a few milliseconds; source
checkouts use the JVM fallback unless native executables are built.

## Editor support

Official editor packages ship with each release and inside platform archives.

- **VS Code:** download `rasta-vscode-<version>.vsix` from the latest release and run
  `code --install-extension rasta-vscode-<version>.vsix`, or choose
  **Extensions: Install from VSIX...** in the Command Palette. The extension requires the
  `kdl-org.kdl` 2.1.3 extension and the installed `jah` command.
- **IntelliJ IDEA:** download `rasta-intellij-<version>.zip` from the latest release and
  use **Settings | Plugins | Install Plugin from Disk...**. The release package targets
  IntelliJ IDEA Ultimate 2026.2 or newer.

Setup, settings, debugging, and local package builds are documented in
[doc/editors.md](doc/editors.md). Package notes live in
[rasta-vscode/README.md](rasta-vscode/README.md) and
[rasta-intellij/README.md](rasta-intellij/README.md).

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

- **Bindings and functions.** `let` binds a value immutably; `mut` allows reassignment.
  `fn` defines named functions, nested functions, and lambdas. Closures, recursion, early
  `return`, and postfix method calls use ordinary function values.
- **Values and composites.** Tuples, structs, ordered enums, declared unions with payloads
  and companion tag enums, and anonymous unions such as `Int | Text` compose values.
  Generics cover `struct` and `union` declarations, and explicit `ref T` cells provide
  shared mutable state.
- **Errors as values.** `Err<E>` carries expected failure inside a union such as
  `Int | Err<Text>`. `panic("reason")` unwinds a defect to the current thread or dread's
  default panic handler. `try` propagates errors, `!` unwraps a union, and `?` catches
  Java runtime exceptions as `Err` values. See [doc/errors.md](doc/errors.md).
- **Pattern matching.** `match` supports literals, guards, bindings, enums, declared union
  payloads, `Err`, tuples, and struct fields, with closed-subject exhaustiveness checks.
- **Contracts and inference.** Hindley–Milner inference keeps annotations optional while
  checking types before execution. Traits support static generic bounds and default
  methods; interfaces provide dynamic dispatch values; `give` attaches implementations.
- **Modules and standard library.** Every `.rasta` file is a module with explicit `use`
  imports and `pub` visibility. Bundled `std` modules provide core, math, collections,
  text, IO, filesystem, OS, time, sync, and testing helpers.
- **Dreads for concurrency.** `dread { spawn { ... } }` runs tasks on JVM virtual threads
  and joins every child before returning. Spawns receive binding snapshots; `ref T` cells
  are shared handles. Native channels and atomics coordinate tasks.
- **Bitsets and reflection.** `bitset of Enum` and `bitset of 0..N` provide compact sets
  with membership, bitwise operations, iteration, and union tag bridging.
  `value.reflect()` returns metadata describing values, fields, variants, and functions.
- **Java interop.** `javaClass("java.lang.StringBuilder").new("one")` exposes public
  constructors, methods, and fields through postfix calls. Checked exceptions become
  `Err`; runtime exceptions panic unless caught with `?`; Java `null` maps to `()`.
- **Toolchain.** `rasta` runs files directly, `jah` embeds Maven 4 for KDL projects and
  serves LSP/DAP to editors, and `rastac` is the compiler front end. Releases include
  native executables for Linux, macOS, and Windows.

The [Rasta Handbook](handbook/README.md) elaborates each topic with complete explanations
and examples.

## Documentation

- [Rasta Handbook](handbook/README.md) · [Introduction](handbook/src/introduction.md) · [Contents](handbook/src/SUMMARY.md)
- [Language reference](doc/language.md) · [Grammar](doc/grammar.md) · [Types](doc/types.md) · [Glossary](doc/glossary.md)
- [Errors](doc/errors.md) · [Patterns](doc/patterns.md) · [Traits and interfaces](doc/traits.md) · [Inference](doc/inference.md)
- [Modules](doc/modules.md) · [Standard library](doc/stdlib.md) · [Enums](doc/enums.md) · [Unions](doc/unions.md)
- [Dreads](doc/dreads.md) · [Java FFI](doc/ffi.md) · [Reflection](doc/reflection.md) · [Rust FFI plan](doc/rust-ffi.md)
- [`rasta` CLI](doc/rasta.md) · [`jah`](doc/jah.md) · [LSP](doc/lsp.md) · [Debugger](doc/debugger.md) · [Engine](doc/engine.md)
- [Building from source](doc/build.md) · [Rasta releases and artifacts](doc/release.md) · [jah versioning and release](doc/jah-release.md)
- [Current build](doc/current-build.md)
- [Editors and debugging](doc/editors.md) · [asdf plugin](doc/asdf.md) · [Roadmap](doc/roadmap.md) · [Performance](doc/performance.md)

## License

Rasta is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. See [LICENSE](LICENSE).
