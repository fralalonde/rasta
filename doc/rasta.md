# `rasta`

`rasta` is the Rasta language interpreter: the fast, direct path from a `.rasta` source
file to execution. It has one job: run a source file.

```sh
rasta hello.rasta    # run a source file
rasta version
rasta help
```

`rasta` accepts one `.rasta` file, parses it, checks the program and its module graph,
and runs it directly on the bootstrap Truffle engine. Output and diagnostics use the
standard Rasta CLI format.

## Command roles

| Command | Role |
|---|---|
| `rasta` | Language interpreter: run a `.rasta` file directly |
| `jah` | Project and build tool: `run`, `check`, `test`, `eval`, `new`, `build`, `serve`, `debug`, `release` |
| `rasta-lsp` | Language server used by editors through `jah serve` |

Everything beyond direct file execution belongs to `jah`: project entry resolution,
checking, tests, evaluation, builds, releases, and editor servers. See [jah.md](jah.md).
The planned JVM bytecode backend belongs to `jah` tooling as well.

## Startup

Native binaries are the default when present. `bin/rasta` and `bin/jah` launch
`build/native/<os>-<arch>/bin/...` first; release archives and `scripts/install-dev.sh`
install those native binaries alongside `rasta-lsp`. On the development host the measured
fresh-process times are roughly **2-4 ms** for native `rasta`/`jah` versus **0.4-0.55 s**
for the JVM launcher because the JVM must initialize and load Truffle.

From a source checkout, see [build.md](build.md):

```sh
mvn -q package                     # jars plus JVM launchers
python3 scripts/build_native.py    # native rasta, jah, rasta-lsp
python3 scripts/smoke_native.py
```

Set `RASTA_USE_JVM=1` to force the JVM launcher or `RASTA_JAVA_OPTS`/`JAVA` to select JVM
options/binary. Release installs already contain the native `bin/rasta` and companion
tools, so installed `rasta file.rasta` starts in milliseconds.
