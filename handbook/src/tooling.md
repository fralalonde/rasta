# Tooling

Rasta's command-line toolchain consists of `rasta`, `jah`, and `rasta-lsp`.
This chapter explains what each command does, how projects are configured, and where to
find build and release details.

## `rasta`: the language interpreter

`rasta` is the fast language interpreter: it runs a source file, evaluates command text,
or reads a REPL session from stdin.

```sh
rasta hello.rasta               # run a source file
rasta -c 'print(6 * 7)'         # run command text
rasta --command 'print(6 * 7)'  # long form
rasta                           # start REPL on stdin
rasta version
rasta help
```

`rasta` parses, checks, and executes its input on the Rasta runtime. With no arguments it
starts a `rasta> ` REPL prompt on a terminal, or reads the full stdin as one unit when
piped; non-unit final values are printed. Project entry resolution, checks, tests, builds,
releases, and editor servers all belong to `jah`.

## `jah`: project and build tool

`jah` owns the project workflow: it runs and checks applications, runs tests, manages
projects and builds, serves LSP/DAP to editors, and prepares releases:

```sh
jah run [file.rasta | dir]    # run the application
jah check [file.rasta | dir]  # check the module graph
jah format [target...]        # format sources with sane defaults
jah test [file.rasta | dir]   # run tests
jah debug [file.rasta | dir]  # DAP debug server on stdin/stdout
jah serve                     # LSP server on stdin/stdout
jah new <name>                # scaffold a project
jah build [maven args...]     # run embedded Maven 4 on the project model
jah release <command>         # prepare and publish semantic releases
jah version
jah help
```

`jah build` embeds Maven 4 (`MavenCling`) in-process; it does not shell out to `mvn`.
A Maven 4 `ModelParser` SPI extension reads the KDL project file and turns it into a
Maven model, so normal Maven goals and arguments work. The default goal is `package`.
`jah build validate` quickly validates the model without running the full lifecycle. The
first plugin-using build can download Maven plugins from
[Maven Central](https://central.sonatype.com/).

### Formatting

`jah format` formats `.rasta` files in place (or checks with `--check`, prints one file
with `--stdout`, or overrides `--indent N` and `--max-width N`). Defaults are four-space
indentation, 100-column soft wrapping, LF endings, a final newline, and at most one blank
line between statements. A leading `#!/usr/bin/env rasta` shebang is preserved, so
executable Rasta scripts can run directly when `rasta` is on `PATH`.

Per-module defaults live in the nearest ancestor `.jahfmt`/`.jahfmt.kdl` or in a
`format { ... }` block in the nearest `Jahfile`:

```kdl
format {
    indent 2
    max-width 80
}
```

Inline directives in comments override the config from that point onward:
`// jahfmt: indent=2, max-width=80`; `// jahfmt: off` and `// jahfmt: on` preserve a
generated range unchanged. Comments and literal spellings stay intact, and formatting is
idempotent.

### The `Jahfile`

A project is described by `Jahfile` or `Jahfile.kdl` in [KDL](https://kdl.dev/):

```kdl
// Jahfile — KDL.
project {
    name "myapp"
    group-id "org.rasta"
    artifact-id "myapp"
    entry "src/main.rasta"
    description "Example project"

    properties {
        flavor "ital"
    }

    dependencies {
        dependency "org.example:lib:1.2.3"
        dependency "org.example:tools" version="4.5.6" scope="test"
    }
}
```

| Key | Default | Meaning |
|---|---|---|
| `name` | directory name | Display name |
| `group-id` | `org.rasta` | Maven groupId |
| `artifact-id` | `name` | Maven artifactId |
| `version` | git-derived | Tag `vX.Y.Z` gives `X.Y.Z`; otherwise short commit id, with `-SNAPSHOT` when dirty; outside git, `0.0.0-SNAPSHOT` |
| `packaging` | `jar` | Maven packaging |
| `entry` | `src/main.rasta` | File run by `jah run` |
| `description` | empty | Maven description |
| `properties { key "value" }` | — | Extra Maven properties |
| `dependencies { dependency "g:a:v" }` | — | Maven dependencies; `version=` and `scope=` props |

The KDL subset supports `//` and `/* */` comments, quoted strings with escapes, numbers,
booleans, bare arguments, `key=value` properties, and nested `{ children }` blocks. A
`.mvn/` directory marks the project root for Maven 4; `jah new` creates one together with
a starter `Jahfile` and `src/main.rasta`.

## `rasta-lsp` and `jah serve`

`jah serve` starts the Rasta language server (`rasta-lsp`) over standard input and output.
Editors use it for:

- syntax and type diagnostics with `file:line:col` messages,
- semantic tokens for syntax coloring,
- completion for keywords, builtins, and identifiers in the document,
- hover documentation for keywords, builtins, and types,
- definition navigation for locals, parameters, functions, types, variants, and imported
  symbols.

The server speaks full-document sync and publishes diagnostics when files open and change.
See the [LSP reference](https://github.com/fralalonde/rasta/blob/main/doc/lsp.md) for the
method table and architecture.

## `jah debug`

`jah debug` starts a Debug Adapter Protocol server on stdin/stdout. It runs the program on
the same Truffle engine with source-level hooks and supports breakpoints across modules,
`next`/`stepIn`/`stepOut`/`continue`/`pause`, stack frames, locals including captured
closure state, expression evaluation, and panic/`Err` stop filters. See
[Editors and debugging](editors.md) for usage from VS Code and IntelliJ.

## Releases

`jah release` prepares semantic releases and drives CI publication:

```sh
jah release major|minor|patch [--push|-y|--yes]
jah release version
jah release list
```

A release prepares the version tag, updates the release plan, and can push the branch and
tag. CI builds native executables for Linux, macOS, and Windows, packages platform
archives and editor packages, and publishes a GitHub Release with checksums and
installers. Release installation always uses the latest published release assets rather
than a source checkout. The command mechanics, Git-derived version rules, release plan,
and CI protocol live in the [`jah` versioning and release reference](https://github.com/fralalonde/rasta/blob/main/doc/jah-release.md);
downloadable assets, archive layouts, installers, and CI packaging live in the
[Rasta releases and artifacts reference](https://github.com/fralalonde/rasta/blob/main/doc/release.md).

## Installing and building

- **Official releases:** install the latest release with the signed-checksum installer
  described in the main README. Release assets include platform archives, installers,
  editor packages, and `asdf-rasta`.
- **asdf:** manage releases through the `asdf-rasta` plugin; see the
  [asdf documentation](https://github.com/fralalonde/rasta/blob/main/doc/asdf.md).
- **From source:** build with JDK 25 and Maven 3.9, then optionally build native
  executables with GraalVM Native Image. The [build guide](https://github.com/fralalonde/rasta/blob/main/doc/build.md)
  covers bootstrap builds, local development installs, native builds, module layout, and
  local archive packaging.

Native executables are the fast path. Release installs and local development installs
contain native `rasta`, `jah`, and `rasta-lsp`, so `rasta hello.rasta` starts
in a few milliseconds. From a source checkout, the `bin/` launchers can use native
executables under `build/native/<os>-<arch>/bin/` when built, and otherwise run jars on
the JVM after checking that `java` on `PATH` (or `JAVA`) is JDK 25 or newer. Set
`RASTA_USE_JVM=1` to force the JVM launcher or `RASTA_JAVA_OPTS` to pass JVM options.

## Versioning

Maven builds use versionless jars and derive the version from git tags through
`qoomon/maven-git-versioning-extension`: a `vX.Y.Z` tag produces `X.Y.Z`, other commits
use a short commit id (with `-SNAPSHOT` on a dirty tree), and a repository before its
first commit uses `0.0.0-SNAPSHOT`. POM files and project `Jahfile` versions stay
versionless, and release tagging sets the published version. The
[`jah` versioning and release reference](https://github.com/fralalonde/rasta/blob/main/doc/jah-release.md)
documents the rules and commands in full.

## Summary

- `rasta` is the fast language interpreter for source files, `-c`/`--command` text, and
  stdin REPL sessions.
- `jah` manages KDL projects, runs checks, formats, tests, and builds, embeds Maven 4,
  serves LSP and DAP through `rasta-lsp`, and prepares releases.
- Release installs provide native executables; source builds and packaging are described
  in the build and release documentation.

Next, [Editors and debugging](editors.md) shows how to connect VS Code and IntelliJ IDEA
to the toolchain.
