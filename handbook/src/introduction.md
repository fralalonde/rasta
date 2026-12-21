# Introduction

Rasta is a language for the [JVM](https://en.wikipedia.org/wiki/Java_virtual_machine)
built on [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/).
It combines a small, regular core with [Hindley–Milner](https://en.wikipedia.org/wiki/Hindley%E2%80%93Milner_type_system)
type inference, present values, errors carried as ordinary values, closed algebraic data
types, and [structured concurrency](https://en.wikipedia.org/wiki/Structured_concurrency)
on JVM virtual threads.

This book is the language manual. It is paired with a shorter reference set in the
repository `doc/` directory. The handbook explains why the pieces fit the way they do and
walks through examples you can run; the reference pages collect the exhaustive rules and
tables.

## Who this book is for

The book assumes experience with at least one programming language. If you have written
Java, Kotlin, Scala, Rust, TypeScript, or Python, most of the notation will feel familiar.
No previous knowledge of Truffle, the JVM bytecode model, or Rasta is required.

You do not need to read the book in one sitting. The early chapters build a complete
mental model of basic programs. Later chapters cover individual parts of the language and
the toolchain in depth.

## What makes Rasta distinctive

Several design choices show up throughout the language:

- **Values are present.** Every expression has a value. Quiet blocks, functions without an
  explicit result, and missing `else` branches produce the unit value `()`. There is no
  `null` in Rasta source.
- **Expected failures are values.** A fallible operation returns a union containing
  `Err<E>`. Defects use `panic` and unwind to the thread or structured concurrency scope's
  default panic handler.
- **Types are closed sums and products.** Structs and declared unions are nominal and
  final. Enums are ordered scalar sets. Anonymous unions such as `Int | Text` model
  one-of-these values without a wrapper class. There is no inheritance hierarchy.
- **Contracts are separate from data.** `trait` declarations support generic code and
  static bounds. `interface` declarations provide dynamic dispatch values. Both are
  attached to types with `give`.
- **Mutation is explicit.** `let` bindings are immutable and `mut` bindings may be
  reassigned. Shared mutable state uses explicit `ref T` cells.
- **Concurrency is scoped.** `dread { spawn { ... } }` starts tasks on virtual threads and
  joins every child before the scope returns. Spawns receive a snapshot of lexical
  bindings; `ref T` cells are explicit shared handles.
- **The standard library is small and visible.** Bundled `std` modules are written in
  Rasta over a small set of builtins and the Java interoperability bridge. Imports are
  explicit.

## How the toolchain is organized

Rasta provides three command-line tools:

| Command | Role |
|---|---|
| `rasta` | Language interpreter: source files, `-c`/`--command` text, stdin REPL |
| `jah` | Project and build tool: run, check, test, new, build, releases, LSP and DAP servers |
| `rasta-lsp` | Language server spoken to editors through `jah serve` |

`rasta` is the direct interpreter for a source file, command text, or stdin REPL session.
`jah` also embeds the Rasta runtime, so `jah run` and `jah debug` execute the same engine
while owning projects, checks, tests, builds, releases, and editor servers. Release
archives ship native executables for all three tools alongside library jars.

## Conventions

Code examples use the `.rasta` extension and can be run with a Rasta installation:

```sh
rasta example.rasta
```

Many chapters use small snippets that rely on a surrounding `main` function or earlier
declarations. Complete programs are shown where the whole file matters. Output is shown
after a block when it clarifies behavior:

```rasta
fn main() {
    print("answer = " + (6 * 7));
}
```

```text
answer = 42
```

Reference documentation links in this book point to the repository files on GitHub so the
book can later be published as a standalone site.

## Current status

The book describes the bootstrap v0 implementation that ships in Rasta releases. The
runtime evaluates programs through a Truffle interpreter, while the static type checker
and module loader validate programs before execution. Features that are planned rather
than implemented are marked as such and summarized in
[Project status and roadmap](status-and-roadmap.md). The reference pages in `doc/` remain
the authority for edge cases and internal details.

## Getting help

- Run `rasta help` or `jah help` for command summaries.
- Read `doc/roadmap.md` for the living implementation plan.
- Use `jah check` to see located syntax and type diagnostics before running a program.
