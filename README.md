# RASTA

Rust on the JVM. RuST + jAvA. Clever huh? A project started on a bad pun. What could go wrong?

Rasta is a general-purpose, strongly typed, imperative programming language that runs on
the Java Virtual Machine (JVM).

Rasta combines Rust-style syntax, full type inference, anonymous union types, and JVM
advances such as [structured concurrency](https://en.wikipedia.org/wiki/Structured_concurrency)
to produce straightforward, compact, expressive code. It also includes tooling to run,
check, format, test, debug, build, package, and release programs, with native executables
for Linux, macOS, and Windows.

It is interpreted, but uses the magic of
[Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/)
for "good enough" performance and can be ahead-of-time compiled with GraalVM Native Image.

## Is this AI slop?

The ideas, constraints and design decisions being Rasta are all mine.

Otherwise yes, this initial implementation has been generated. Because otherwise I would
have lost myself along the way trying to write all of this. And you know what? the
resulting code isn't even half bad.

I'm not expecting anyone (other than me) to deal with the code directly at this point.
You may point your own agent at it though.

## Influences

I love both Java and Rust. I've been interested in BEAM for a long time. I think Ceylon
should have won over Kotlin. And some days I miss Pascal.

## The Rasta Handbook

The [Rasta Handbook](handbook/README.md) is the guided manual for the language and
toolchain. It covers the language from first principles, works through runnable examples,
and explains testing, tooling, and editor integration.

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

The installers verify `SHA256SUMS`, install versioned native `rasta`, `jah`, and
`rasta-lsp` binaries under `${RASTA_HOME:-$HOME/.rasta}`, update the `current`/`default`
links, and configure `current/bin` on your shell profile. Open a new shell, then verify
the tools:

```sh
rasta version
jah version
```

Released archives contain native executables and do not require a JDK. Building from
source requires JDK 25 or newer and Maven 3.9 or newer on `PATH`; building native
executables additionally requires a GraalVM JDK 25 or newer with `native-image` on
`PATH`. No version manager is required. See [Building from source](doc/build.md) for
requirements, native builds, and local packaging.

## Quick start

`rasta` is the language interpreter: it runs a source file, evaluates command text with
`-c`/`--command`, or starts a REPL on stdin (also usable with piped input). `jah` is the
project and build tool for running, checking, formatting, testing, scaffolding, building,
serving LSP/DAP, and releasing projects. `rasta-lsp` is the language server started by
`jah serve`.

```sh
rasta hello.rasta           # run a source file
rasta -c 'print(6 * 7)'     # evaluate source text
jah new myapp               # create a KDL project
cd myapp
jah run                     # run the project entry
jah check                   # parse and type check the module graph
jah format                  # format sources with sane defaults
jah test                    # run discovered tests
jah build validate          # validate through embedded Maven 4
jah serve                   # start the LSP server on stdin/stdout
```

Rasta source files can begin with `#!/usr/bin/env rasta` and run directly when `rasta` is
on `PATH`; the parser skips the header, and `jah format` preserves it. See
[`jah`](doc/jah.md) for formatting configuration, project manifests, build commands,
debugging, and releases.

## Editor support

Official editor packages ship with each release and inside platform archives.

- **VS Code:** download `rasta-vscode-<version>.vsix` from the latest release and run
  `code --install-extension rasta-vscode-<version>.vsix`, or choose
  **Extensions: Install from VSIX...** in the Command Palette. The extension requires
  VS Code 1.90 or newer, the `kdl-org.kdl` 2.1.3 extension, and the installed `jah`
  command.
- **IntelliJ IDEA:** download `rasta-intellij-<version>.zip` from the latest release and
  use **Settings | Plugins | Install Plugin from Disk...**. The release package targets
  IntelliJ IDEA Ultimate 2026.2 or newer; building against a 2024.3 SDK produces the
  legacy variant.

Setup, settings, debugging, and local package builds are documented in
[doc/editors.md](doc/editors.md). Package notes live in
[rasta-vscode/README.md](rasta-vscode/README.md) and
[rasta-intellij/README.md](rasta-intellij/README.md).

## Language sketch

Functions use `fn`, immutable bindings use `let`, and mutable bindings use `mut`. Values
are passed by value; explicit `ref T` cells provide shared mutable state. `()` is the
_unit_ type. Expected failures are `Err` values rather than exceptions; `panic` handles
defects.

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
  Generics cover functions, `struct` declarations, and `union` declarations, while
  explicit `ref T` cells provide shared mutable state.
- **Errors as values.** `Err<E>` carries expected failure inside a union such as
  `Int | Err<Text>`. `panic("reason")` unwinds a defect to the current thread or dread's
  default panic handler. `try` propagates errors, `!` unwraps an `Err` alternative, and
  `?` catches Java runtime exceptions as `Err` values. See [doc/errors.md](doc/errors.md).
- **Pattern matching.** `match` supports literals, guards, bindings, enums, declared union
  payloads, `Err`, tuples, and struct fields, with closed-subject exhaustiveness checks.
- **Contracts and inference.** Hindley–Milner inference keeps annotations optional while
  checking types before execution. Generic functions support trait bounds, and generic
  `struct` and `union` declarations support type parameters. Traits provide default and
  required methods, interfaces provide dynamic dispatch values, and `give` attaches
  implementations.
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
- **Host runtime.** Built-in `Bytes`, `BytesBuilder`, `Reader`/`Writer` streams, Java NIO
  `Path`/filesystem operations, process capture and pipes, script arguments/path/exit,
  and JDK-backed SHA-256, raw DEFLATE/CRC32, and ZIP helpers support system scripting.
  The repository's build, package, smoke, and benchmark scripts are written in Rasta.
- **Toolchain.** `rasta` runs files, `-c`/`--command` text, and stdin REPL sessions.
  `jah` embeds Maven 4 for KDL projects and provides `run`, `check`, `format`, `test`,
  `new`, `build`, `serve`, `debug`, and `release`. `rasta-lsp` provides LSP diagnostics,
  completion, hover, semantic tokens, and definition navigation; `jah debug` provides DAP
  debugging. Releases include native executables for Linux, macOS, and Windows.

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
- [Current build](doc/current-build.md) · [Host runtime](doc/host.md)
- [Editors and debugging](doc/editors.md) · [asdf plugin](doc/asdf.md) · [Roadmap](doc/roadmap.md) · [Performance](doc/performance.md)

## License

Rasta is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. See [LICENSE](LICENSE).
