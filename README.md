# RASTA

Rust on the JVM. RuST + jAvA. Clever huh? A project started on a bad pun. What could go wrong?

Rasta is a strongly typed, imperative language with Rust-ish syntax and the JVM underneath.
Full type inference, anonymous union types, errors as values, structured concurrency on
virtual threads, and straight-up Java interop. It runs on [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/),
so you can run a file without a build step and still get "good enough" speed. GraalVM
Native Image can turn it into a real native binary when you want one.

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

## Install

Grab the latest release. Linux and macOS:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh
```

Windows PowerShell:

```powershell
irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1 | iex
```

The installers check `SHA256SUMS` and drop versioned `rasta`, `jah`, and `rasta-lsp`
binaries under `${RASTA_HOME:-$HOME/.rasta}`. They wire up `current/bin` in your shell
profile too. Open a new shell and sanity-check:

```sh
rasta version
jah version
```

No JDK needed for releases. Building from source takes JDK 25+ and Maven 3.9+ on `PATH`;
native builds also need a GraalVM JDK 25+ with `native-image`. No version manager. See
[doc/build.md](doc/build.md) for the details.

## What you get

`rasta` runs a file, takes code with `-c`/`--command`, or starts a REPL on stdin. `jah` is
the project tool: `new`, `run`, `check`, `format`, `test`, `build`, `serve`, `debug`, and
`release`. `rasta-lsp` is the language server behind `jah serve`.

```sh
rasta hello.rasta           # run a file
rasta -c 'print(6 * 7)'     # run some code
jah new myapp               # make a project
cd myapp
jah run                     # run it
jah check                   # parse + typecheck
jah format                  # tidy the source
jah test                    # run tests
jah build validate          # validate with embedded Maven 4
jah serve                   # LSP on stdin/stdout
```

Scripts can start with `#!/usr/bin/env rasta` and execute directly when `rasta` is on
`PATH`; the parser skips the header, and `jah format` keeps it.

## A small taste

`fn` for functions. `let` for immutable bindings, `mut` when they aren't. Values pass by
value unless you use a `ref T` cell. `()` is unit. Expected failures come back as `Err`;
`panic` means a bug.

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

The rest is cut from the same cloth: pattern matching with exhaustiveness checks, generics
with traits and interfaces, first-class modules, a small standard library, bitsets,
reflection, checked Java calls through `javaClass(...)`, and `dread` for structured
concurrency on virtual threads. Bytes, streams, paths, processes, SHA-256, DEFLATE/CRC32,
and ZIP are built in too, so the build and package scripts are written in Rasta itself.

## Editors

- **VS Code:** install `rasta-vscode-<version>.vsix` from the latest release. Needs VS
  Code 1.90+, the `kdl-org.kdl` 2.1.3 extension, and `jah`.
- **IntelliJ IDEA:** install `rasta-intellij-<version>.zip` via
  **Settings | Plugins | Install Plugin from Disk...**. Targets Ultimate 2026.2+.

Both speak LSP for diagnostics, completion, and navigation, and DAP for `jah debug`.
Setup and local packaging are in [doc/editors.md](doc/editors.md).

## Docs

The [Rasta Handbook](handbook/README.md) is the guided tour. Everything else lives in
[`doc/`](doc/):

- [Language](doc/language.md), [types](doc/types.md), [errors](doc/errors.md),
  [patterns](doc/patterns.md), [traits](doc/traits.md), [modules](doc/modules.md),
  [dreads](doc/dreads.md), [Java FFI](doc/ffi.md)
- [`rasta` CLI](doc/rasta.md), [`jah`](doc/jah.md), [LSP](doc/lsp.md),
  [debugger](doc/debugger.md), [engine](doc/engine.md)
- [Building from source](doc/build.md), [releases](doc/release.md),
  [release versioning](doc/jah-release.md), [current build](doc/current-build.md),
  [host runtime](doc/host.md), [roadmap](doc/roadmap.md), [performance](doc/performance.md)

## License

Rasta is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. See [LICENSE](LICENSE).
