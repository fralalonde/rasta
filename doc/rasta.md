# `rasta`

`rasta` is the Rasta language interpreter: the fast, direct path from Rasta code to
execution. It runs a source file, evaluates command text, or starts a REPL reading stdin.

```sh
rasta hello.rasta              # run a source file
rasta -c 'print(6 * 7)'        # run command text
rasta --command 'print(6 * 7)' # long form
rasta                          # start REPL (reads stdin)
rasta version
rasta help
```

A file or command string is parsed, checked, and run directly on the bootstrap Truffle
engine. `-c` and `--command` execute their argument like a source file; the `=` form
`--command=<code>` is also accepted. Output and diagnostics use the standard Rasta CLI
format.

## REPL and stdin

With no arguments, `rasta` reads source from standard input. In a terminal it shows a
`rasta> ` prompt (with `...> ` continuation lines for open blocks) and runs each entry,
printing non-unit values. In a pipe it reads the full stdin as one Rasta unit and prints
the final value when it is not `()`, so code can be piped directly:

```sh
printf 'print(6 * 8)\n' | rasta
rasta -c 'print(6 * 7)'
```

The REPL keeps top-level declarations available for later entries. Declarations are
validated through the normal checker; errors are printed without ending the session.

## Command roles

| Command | Role |
|---|---|
| `rasta` | Language interpreter: files, `-c`/`--command` text, stdin REPL |
| `jah` | Project and build tool: `run`, `check`, `test`, `format`, `new`, `build`, `serve`, `debug`, `release` |
| `rasta-lsp` | Language server used by editors through `jah serve` |

Everything beyond execution belongs to `jah`: project entry resolution, checking, tests,
builds, releases, and editor servers. See [jah.md](jah.md).
The planned JVM bytecode backend belongs to `jah` tooling as well.

## Executable scripts

A Rasta script can begin with a shebang line such as `#!/usr/bin/env rasta`; the parser
skips that first line. With `rasta` on `PATH` (for a checkout, add `bin/` to `PATH`), the
script can be executed directly and receives its trailing arguments verbatim:

```rasta
#!/usr/bin/env rasta
fn main() {
    print(scriptPath().name()!);
    print(argCount());
}
```

```sh
chmod +x tool.rasta
./tool.rasta --flag value
```

The repository's build, package, release, smoke, and benchmark scripts use this header.
`jah format` preserves a leading shebang line.

## Startup

Native binaries are the default when present. `bin/rasta` and `bin/jah` launch
`build/native/<os>-<arch>/bin/...` first; release archives and `scripts/install-dev.sh`
install those native binaries alongside `rasta-lsp`. On the development host the measured
fresh-process times are roughly **2-4 ms** for native `rasta`/`jah` versus **0.4-0.55 s**
for the JVM launcher because the JVM must initialize and load Truffle.

From a source checkout, see [build.md](build.md):

```sh
mvn -q package                     # jars plus JVM launchers
bin/rasta scripts/build_native.rasta    # native rasta, jah, rasta-lsp
bin/rasta scripts/smoke_native.rasta
```

Set `RASTA_USE_JVM=1` to force the JVM launcher or `RASTA_JAVA_OPTS`/`JAVA` to select JVM
options/binary. When falling back to jar execution, `bin/rasta` and `bin/jah` check that
`java` on `PATH` (or `JAVA`) is JDK 25 or newer and fail with installation guidance when
it is missing or too old. Release installs already contain the native `bin/rasta` and
companion tools, so installed `rasta file.rasta` starts in milliseconds.
