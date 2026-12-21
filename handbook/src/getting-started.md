# Getting started

This chapter installs Rasta, runs a first program, and introduces the commands used
throughout the book.

## Install Rasta

Official releases are published on
[GitHub Releases](https://github.com/fralalonde/rasta/releases/latest). On Linux and macOS,
install the latest release with:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh
```

On Windows PowerShell:

```powershell
irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1 | iex
```

The installer downloads the archive for your platform, verifies `SHA256SUMS`, installs it
under `${RASTA_HOME:-${RSDK_HOME:-$HOME/.rsdk}/tools/rasta}/<version>`, points `current`
at that version, and adds the stable `current/bin` directory to your shell profile. The
same layout is recognized by [rsdk](https://github.com/fralalonde/rsdk). Restart your
shell or open a new terminal after installing.

Verify the installation:

```sh
rasta version
jah version
```

Release manager metadata, archives, and installer options are documented in
[Rasta releases and artifacts](https://github.com/fralalonde/rasta/blob/main/doc/release.md).
To build from a source checkout, see
[Building from source](https://github.com/fralalonde/rasta/blob/main/doc/build.md).

## Your first program

Create a file named `hello.rasta`:

```rasta
fn main() {
    print("Hello from Rasta");
}
```

Run it with the primary interpreter command:

```sh
rasta hello.rasta
```

```text
Hello from Rasta
```

`rasta` is the language interpreter: it runs a source file directly. Before running, the
compiler parses the file and checks its types. To check without executing, use `jah`:

```sh
jah check hello.rasta
```

A successful check prints:

```text
irie: hello.rasta
```

Use `rasta -c` or `rasta --command` for quick source text:

```sh
rasta -c 'print(6 * 7)'
```

```text
42
```

## How a Rasta file runs

Every `.rasta` file is a module. The simple program above is a single root module:

1. Top-level statements run from top to bottom.
2. If the file declares a zero-argument `fn main()`, it runs after the top-level
   statements.
3. The file's last expression is not printed automatically; use `print` or a standard
   library helper such as `std.io.println`.

Rasta's core builtins are listed in the
[language reference](https://github.com/fralalonde/rasta/blob/main/doc/language.md).

`print` is a builtin that renders any value followed by a newline and returns `()`. Text
concatenation uses `+`:

```rasta
fn main() {
    let language = "Rasta";
    print("Hello, " + language + "!");
}
```

```text
Hello, Rasta!
```

## A tour of the commands

The `rasta` command is the fast language interpreter and the shortest path from source
to execution:

```sh
rasta hello.rasta               # run a source file
rasta -c 'print(6 * 7)'         # run command text
rasta --command 'print(6 * 7)'  # long form
rasta                           # start REPL on stdin
rasta version
rasta help
```

With no arguments, `rasta` reads stdin. A terminal gets a `rasta> ` prompt with
continuation lines for open blocks; piped input runs as one Rasta unit and prints a
non-unit final value. Declarations from earlier REPL entries stay available for later
entries.

`jah` is the project and build tool. It owns project entry resolution, checking, tests,
builds, releases, and editor servers. It reads a KDL manifest named `Jahfile` (or
`Jahfile.kdl`) and embeds Maven 4 for builds:

```sh
jah new myapp                   # create a project
cd myapp
jah run                         # run the project entry
jah check                       # parse and type check
jah test                        # run tests
jah build validate              # validate through embedded Maven 4
jah serve                       # start the LSP server on stdin/stdout
jah debug                       # start the DAP debug server on stdin/stdout
```

## Create a project

Create a small project and inspect the generated files:

```sh
jah new myapp
cd myapp
```

`jah new` scaffolds a project directory with a KDL `Jahfile`, a `.mvn/` marker directory,
and `src/main.rasta`:

```kdl
project {
    name "myapp"
    group-id "org.rasta"
    artifact-id "myapp"
    entry "src/main.rasta"
}
```

The generated `src/main.rasta` contains a `fn main()`. Run it:

```sh
jah run
```

Inside the project directory, `jah run` finds the entry declared in the `Jahfile` and
runs it through the runtime; `rasta src/main.rasta` runs the entry file directly. `jah
build validate` builds and validates the project model through embedded Maven 4. The first plugin-using build may download Maven
plugins from [Maven Central](https://central.sonatype.com/); the embedded model keeps
validation quick by avoiding the external `mvn` command.

## Command roles

Rasta's commands have distinct jobs:

| Command | Use it for |
|---|---|
| `rasta` | Language interpreter: files, `-c`/`--command` text, stdin REPL |
| `jah` | Project and build tool: run, check, test, new, build, serve, debug, release |
| `rasta-lsp` | Language-server implementation launched by `jah serve` |

The `bin/rasta` and `bin/jah` launchers prefer a built native executable when one is
present and otherwise use the JVM. Installed releases and local development installs
contain native executables, so `rasta hello.rasta` starts in a few milliseconds.

## Installing editors

Rasta provides a VS Code extension and an IntelliJ IDEA plugin. Both use the installed
`jah` command for language-server and debugger support. Release assets include
`rasta-vscode-<version>.vsix` and `rasta-intellij-<version>.zip`; the
[Editors and debugging](editors.md) chapter covers installation and configuration.

## Where to go next

You now have a working toolchain and have run a program. The next chapter explains values,
bindings, and explicit references. If you prefer to see a complete program first, run any
file in the repository's `examples/` directory with `rasta`.
