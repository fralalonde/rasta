# RASTA

JVM language. Rust manners. Java home. Truffle engine.
GC runs, you don't. No lifetimes. No null. No async.

**Blunt. One love.**

```rasta
wuk main() {
    fi x = 40 + 2;
    print("x = " + x);
}
```

## Vibe

- **GC first.** No lifetimes, no borrow checker sermon. References live.
- **Dreads, not threads.** Structured concurrency. `dread { spawn { } }` joins before leaving. No async/await. Ever.
- **Clot, not exception.** `bleed` raises. `clot { } catch e { }` heals. Missing = `nada`, never null.
- **Hindley-Milner.** Types inferred. No annotations needed. Spec now, checker next.
- **Values by default.** `valahala` = JVM value types. `ref` = real reference, explicit. No hidden identity.
- **`jah` built in.** KDL `Jahfile`. Cargo manners: `jah run` runs the app. Maven 4 inside. Never Gradle.
- **`wuk` = function. `fi` = fixed. `vary` = movable.** Short words, short code.
- **`selecta`, `marley`.** Reserved. Wordplay pending. See [doc/selecta.md](doc/selecta.md), [doc/marley.md](doc/marley.md).

## Quick start

Needs JDK 25+ and Maven 3.9+ only to bootstrap. Build:

```sh
mvn -q package
```

Then:

```sh
bin/jah run                         # runs Jahfile entry (examples/hello.rasta)
bin/jah run examples/wuk.rasta      # run a file
bin/rastac check examples/hello.rasta
bin/jah new myapp                   # scaffold KDL project
bin/jah run myapp                   # run its main
(cd myapp && ../bin/jah build validate)   # Maven 4 reads KDL Jahfile
```

From a Rasta project dir:

```sh
jah run                  # Cargo style. No args. Jahfile entry.
jah check                # parse only
jah build                # embedded Maven 4 runs package on KDL model
jah build validate       # pass any Maven goal/args
```

`jah build` first time may pull Maven plugins from Central. `validate` is instant.

## Layout

| Module | What | Artifact |
|---|---|---|
| `rasta-lang/` | Truffle language engine | `rasta-lang/target/rasta-lang.jar` |
| `rastac/` | Compiler front-end CLI | `rastac/target/rastac.jar` |
| `jah/` | Build tool CLI | `jah/target/jah.jar` |
| `examples/` | Runnable Rasta | — |
| `doc/` | Blunt truth | — |

Artifacts are **versionless**. Filenames carry no version. Version comes from git via [qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension):

- git tag `vX.Y.Z` → released `X.Y.Z`
- other commits → short commit id (`-SNAPSHOT` if dirty)
- no git → `0.0.0-SNAPSHOT`

Never edit versions in POMs. Tag to release.

Bootstrap is **Maven 3**. `jah` itself embeds **Maven 4** (`MavenCling`) and reads KDL `Jahfile` through a Maven 4 `ModelParser` SPI plugin (the polyglot replacement). Maven 3 builds jah. jah builds Rasta apps. Never Gradle.

## Status — blunt

**Live in bootstrap v0**

- Lexer, recursive-descent parser, clear `file:line:col` errors
- Tree-walk evaluator on real Truffle: registration, `Context`, `CallTarget`, `RootNode`
- `fi`, `vary`, assignment, shadowing, `wuk`, lambdas, closures, recursion, `return`
- `if/else` expressions, arithmetic, comparisons, bools, Text, `.length`, `print`, `len`
- `Clot`: `bleed`, `clot/catch`, `.message`, runtime errors are Clots
- Dreads: `dread { spawn { } }` on Java virtual threads, join-all, Clot propagation
- `jah` with KDL `Jahfile`, Maven 4 embedded, `ModelParser` SPI, `run`/`check`/`new`/`build`
- `rastac check` / `rastac run`
- 50 tests. `mvn test`.

**Next, in order**

1. Hindley-Milner inference + type checker ([doc/inference.md](doc/inference.md))
2. Truffle frames + DSL specializations (kill the Env maps)
3. `valahala` value types, explicit `ref`, `Maybe[T]` (no null) ([doc/valahala.md](doc/valahala.md))
4. `selecta` pattern matching, `marley` (TBD)
5. JVM bytecode backend (`rastac` is front-end only now)
6. `jah test`, deps, publish, package Rasta apps

## Docs

- [Language](doc/language.md) · [Grammar](doc/grammar.md) · [Glossary](doc/glossary.md)
- [Clot](doc/clot.md) · [Dreads](doc/dreads.md)
- [Inference](doc/inference.md) · [Valahala](doc/valahala.md)
- [jah](doc/jah.md) · [selecta](doc/selecta.md) · [marley](doc/marley.md)
- [Engine](doc/engine.md)

## One love

No null. No borrowed pointers. No callback hell. No XML build files. No Gradle.
Blunt code, clear errors, all dreads join. Irie.
