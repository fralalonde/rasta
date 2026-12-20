# `rasta`

`rasta` is the primary Rasta language command, the shortest path from a source file to
execution. It parallels `python` and `perl`: the interpreter comes first, while `jah` is
the project/build tool and `rastac` is the compiler front end.

```sh
rasta hello.rasta               # run a source file
rasta run [file.rasta | dir]    # run a file or the Jahfile project entry
rasta check [file.rasta | dir]  # parse and type check the module graph
rasta test [file.rasta | dir]   # run tests (tests/**/*.rasta or *_test.rasta)
rasta eval 'print(6 * 7)'       # run source text
rasta version
rasta help
```

With a source file argument, `rasta` runs the file directly. Inside a project directory
(`Jahfile`/`Jahfile.kdl` or `src/main.rasta`), `rasta` and `rasta run` resolve the
`entry "..."` from the manifest, falling back to `src/main.rasta`. Outside a project,
`rasta` prints usage. `rasta check` and `rasta test` use the same module graph,
type checker, and test discovery as `jah` and `rastac`.

## Command roles

| Command | Role |
|---|---|
| `rasta` | Primary interpreter: run files, check, test, eval |
| `jah` | Build and project tool: Maven 4, KDL Jahfile, LSP/DAP, releases |
| `rastac` | Compiler front end: `check` and `run` today; JVM bytecode backend later |
| `rasta-lsp` | Language server used by editors through `jah serve` |

`rastac` is a compiler front-end command in the same family as `javac`; it does not
currently emit standalone native executables. Native release executables come from
GraalVM Native Image in the release build.

## Startup

Native binaries are the default when present. `bin/rasta`, `bin/jah`, and `bin/rastac`
launch `build/native/<os>-<arch>/bin/...` first; release archives and
`scripts/install-dev.sh` install those native binaries. On the development host the
measured fresh-process times are roughly **2-4 ms** for native `rasta`/`jah` versus
**0.4-0.55 s** for the JVM launcher because the JVM must initialize and load Truffle.

For a source checkout, see [build.md](build.md):

```sh
mvn -q package                     # jars plus JVM launchers
python3 scripts/build_native.py    # native rasta, jah, rastac, rasta-lsp
python3 scripts/smoke_native.py
```

Set `RASTA_USE_JVM=1` to force the JVM launcher or `RASTA_JAVA_OPTS`/`JAVA` to select JVM
options/binary. Release installs already contain the native `bin/rasta` and companion
tools, so installed `rasta file.rasta` starts in milliseconds.
