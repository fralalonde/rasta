# RASTA

Truffle language for the JVM. Values first. No null. No async. No inheritance.
**Blunt. One love.**

```rasta
wuk main() {
    fix x = 40 + 2;
    print("x = " + x);
}
```

## Vibe

- **GC runs. You don't.** No lifetimes.
- **Dreads, not threads.** Structured concurrency. `dread { spawn { } }` joins before leaving. No async/await. Ever.
- **Clot, not exception.** `bleed` raises. `clot { } catch e { }` heals. Missing = `nada`, never null.
- **Hindley-Milner.** Types inferred. No annotations required. Spec now, checker next.
- **Values by default.** `valahala` = JVM value types. `ref` = explicit reference. No hidden identity.
- **No inheritance.** Closed structs and enums. No subclassing. Traits are monomorphized contracts. Interfaces are dynamic dispatch without a hierarchy.
- **Anonymous union types.** `Int | Text` inline, no wrapper declaration. Narrow with `is`.
- **First-class enums.** Closed, ordered. Pass, return, compare, `ord`, `succ`, `pred`, print.
- **Tuples and structs.** `(1, "a", true)`, `struct Point { x: Int, y: Int }`, `Point { x: 1, y: 2 }`.
- **`wuk` = function. `fix` = fixed. `vary` = movable.** Short words, short code.
- **`jah` built in.** KDL `Jahfile`. `jah run` runs the app. Maven 4 inside. `jah serve` = LSP server.

## Lore

- Rasta is built in respect and honor of Rastafari heritage and the people who keep it alive.
- We borrow the lexicon with respect. We never borrow people, sacred figures, or icons as mascots, characters, or punchlines.
- Rasta fights oppression. It breaks the colonial architecture of software: lock-in, surveillance, extraction, gatekeeping. Zion is a free commons. Babylon is a cage with a license. Build for Zion. Bruck Babylon.
- Not a novelty. Years of reasoning. The tooling finally caught up. Blunt and serious.

## Quick start

Needs JDK 25+ and Maven 3.9+ to bootstrap. Build:

```sh
mvn -q package
```

Then:

```sh
bin/jah run                         # runs Jahfile entry (examples/hello.rasta)
bin/jah run examples/roots.rasta    # run a file
bin/rastac check examples/hello.rasta
bin/jah new myapp                   # scaffold KDL project
bin/jah run myapp                   # run its main
(cd myapp && ../bin/jah build validate)   # Maven 4 reads KDL Jahfile
bin/jah serve                       # LSP server on stdin/stdout
```

From a Rasta project dir:

```sh
jah run                  # no args. runs Jahfile entry.
jah check                # parse only
jah build                # embedded Maven 4 runs package on KDL model
jah build validate       # pass any Maven goal/args
jah serve                # LSP: diagnostics, semantic tokens, completion, hover
```

`jah build` first time may pull Maven plugins from Central. `validate` is instant.

## Layout

| Module | What | Artifact |
|---|---|---|
| `rasta-lang/` | Truffle language engine | `rasta-lang/target/rasta-lang.jar` |
| `rasta-lsp/` | LSP server (`jah serve`) | `rasta-lsp/target/rasta-lsp.jar` |
| `rastac/` | Compiler front-end CLI | `rastac/target/rastac.jar` |
| `jah/` | Build tool CLI | `jah/target/jah.jar` |
| `examples/` | Runnable Rasta, simple to gnarly | — |
| `doc/` | Blunt truth | — |

Artifacts are **versionless**. Filenames carry no version. Version comes from git tags via
[qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension):

- git tag `vX.Y.Z` → released `X.Y.Z`
- other commits → short commit id (`-SNAPSHOT` if dirty)
- no git → `0.0.0-SNAPSHOT`

Never edit versions in POMs. Tag to release.

Bootstrap is **Maven 3**. `jah` itself embeds **Maven 4** (`MavenCling`) and reads KDL
`Jahfile` through a Maven 4 `ModelParser` SPI extension. Maven 3 builds jah. jah builds
Rasta apps. No Gradle.

## Status — blunt

**Live in bootstrap v0**

- Lexer, recursive-descent parser, clear `file:line:col` errors
- Tree-walk evaluator on real Truffle: registration, `Context`, `CallTarget`, `RootNode`
- `fix`, `vary`, assignment, shadowing, `wuk`, lambdas, closures, recursion, `return`
- `if/else` expressions, arithmetic, comparisons, bools, Text, tuples, structs, enums
- `enum`: closed ordered first-class values, qualified `Tide.Low`, `ord`/`succ`/`pred`, compare
- Tuples `(a, b, c)` with `.0`, `.1`; structs with fields, equality, display
- Builtins: `print`, `len` (Text/Tuple), `ord`, `succ`, `pred`
- `Clot`: `bleed`, `clot/catch`, `.message`, runtime errors are Clots
- Dreads: `dread { spawn { } }` on JVM virtual threads, join-all, Clot propagation
- `jah` with KDL `Jahfile`, Maven 4 embedded, `ModelParser` SPI, `run`/`check`/`new`/`build`/`serve`
- LSP server: parse diagnostics, semantic tokens (syntax coloring), completion, hover
- `rastac check` / `rastac run`
- GitHub Actions CI: Maven build, tests, example smoke runs
- `mvn test` runs all tests.

**Next**

1. Hindley-Milner inference + type checker with anonymous unions, enums, tuples, structs, traits/interfaces ([doc/inference.md](doc/inference.md), [doc/types.md](doc/types.md))
2. Truffle frames + DSL specializations (replace the Env maps)
3. `valahala` value types, explicit `ref`, null-free optionals ([doc/valahala.md](doc/valahala.md))
4. Trait monomorphization + interface dispatch ([doc/traits.md](doc/traits.md))
5. `is` union narrowing ([doc/unions.md](doc/unions.md)) and destructuring
6. JVM bytecode backend (`rastac` is front-end only now)
7. `jah test`, deps, publish, package Rasta apps

## Docs

- [Language](doc/language.md) · [Grammar](doc/grammar.md) · [Types](doc/types.md) · [Glossary](doc/glossary.md)
- [Clot](doc/clot.md) · [Dreads](doc/dreads.md)
- [Enums](doc/enums.md) · [Unions](doc/unions.md) · [Traits and interfaces](doc/traits.md)
- [Inference](doc/inference.md) · [Valahala](doc/valahala.md)
- [jah](doc/jah.md) · [LSP](doc/lsp.md) · [Engine](doc/engine.md)

## One love

No null. No borrowed pointers. No callback hell. No XML build files. No inheritance.
Blunt code, clear errors, all dreads join. Irie.
