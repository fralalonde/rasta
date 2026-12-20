# Tooling

Rasta's command-line toolchain consists of `rasta`, `jah`, `rastac`, and `rasta-lsp`.
This chapter explains what each command does, how projects are configured, and where to
find build and release details.

## `rasta`: the primary interpreter

`rasta` is the main interpreter command:

```sh
rasta hello.rasta                # run a source file directly
rasta run [file.rasta | dir]     # run a file or the project entry
rasta check [file.rasta | dir]   # parse and type check the module graph
rasta test [file.rasta | dir]    # run tests
rasta eval 'print(6 * 7)'        # evaluate source text
rasta version
rasta help
```

With a source file, `rasta` runs the file directly. In a project directory containing a
`Jahfile`/`Jahfile.kdl` or `src/main.rasta`, `rasta` and `rasta run` resolve the entry
from the manifest, falling back to `src/main.rasta`. `rasta check` and `rasta test` use the
same module graph, type checker, and test discovery as `jah` and `rastac`.

## `jah`: project and build tool

`jah` manages projects, runs builds, and serves language and debug protocols to editors:

```sh
jah run [file.rasta | dir]    # run the application
jah check [file.rasta | dir]  # check the module graph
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

## `rastac`: compiler front end

`rastac` is the compiler front-end command:

```sh
rastac check file.rasta
rastac run file.rasta
```

It validates and executes Rasta programs through the same engine and checker. It is the
entry point for the planned JVM bytecode backend; the bootstrap v0 toolchain interprets
programs through Truffle and does not yet emit standalone bytecode applications.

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
contain native `rasta`, `jah`, `rastac`, and `rasta-lsp`, so `rasta hello.rasta` starts
in a few milliseconds. From a source checkout, the `bin/` launchers can use native
executables under `build/native/<os>-<arch>/bin/` when built, and otherwise run jars on
the JVM. Set `RASTA_USE_JVM=1` to force the JVM launcher, `RASTA_JAVA_OPTS` to pass JVM
options, or `JAVA` to choose the Java executable.

## Versioning

Maven builds use versionless jars and derive the version from git tags through
`qoomon/maven-git-versioning-extension`: a `vX.Y.Z` tag produces `X.Y.Z`, other commits
use a short commit id (with `-SNAPSHOT` on a dirty tree), and a repository before its
first commit uses `0.0.0-SNAPSHOT`. POM files and project `Jahfile` versions stay
versionless, and release tagging sets the published version. The
[`jah` versioning and release reference](https://github.com/fralalonde/rasta/blob/main/doc/jah-release.md)
documents the rules and commands in full.

## Summary

- `rasta` runs, checks, tests, and evaluates Rasta code directly.
- `jah` manages KDL projects, embeds Maven 4 for builds, serves LSP and DAP, and prepares
  releases.
- `rastac` is the compiler front end; `rasta-lsp` powers `jah serve`.
- Release installs provide native executables; source builds and packaging are described
  in the build and release documentation.

Next, [Editors and debugging](editors.md) shows how to connect VS Code and IntelliJ IDEA
to the toolchain.
