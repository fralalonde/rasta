# jah

Built-in build tool. Maven 4 engine. KDL manifest. No Gradle. Ever.

## Commands

```sh
jah run [file.rasta | dir]    # run app. no args = cwd/Jahfile entry.
jah check [file.rasta | dir]  # parse and type check the module graph. No run.
jah format [--check] [target...]  # format sources (in place) with sane defaults
jah test [file.rasta | dir]   # run tests (tests/**/*.rasta or *_test.rasta)
jah debug [file.rasta | dir]  # DAP debug server on stdin/stdout
jah new <name>                # scaffold: KDL Jahfile, src/main.rasta, .mvn/
jah build [maven args...]     # embedded Maven 4 on KDL model. default goal: package
jah serve                     # LSP server on stdin/stdout
jah release <command>         # semantic releases: major/minor/patch, version, list, ci
jah version
jah help
```

Examples:

```sh
jah new myapp
jah run myapp
cd myapp && jah build validate
jah serve
```

`jah run` executes Rasta directly on `rasta-lang`. For a zero-arg `fn main()`, it runs it.
`rasta` is the direct language interpreter for a source file (`rasta file.rasta`); see
[rasta.md](rasta.md). `jah` owns the rest of the workflow: run, check, test, new,
build, format, serve, debug, and release. The source `bin/rasta` and `bin/jah` launchers prefer a
built native executable under `build/native/<os>-<arch>/bin/` for millisecond startup,
with `RASTA_USE_JVM=1` forcing the JVM launcher and `RASTA_JAVA_OPTS`/`JAVA` passing JVM
options or selecting the JVM binary.

`jah run` and `jah check` load the entry file and its explicit `use` imports from the entry
source root (plus bundled `std` modules) as one module graph. `jah check` reports
visibility, missing-import, duplicate-definition, cycle, and type errors with source
locations. Source snippets run through `rasta -c`/`--command` or the `rasta` REPL; see
[rasta.md](rasta.md). See [modules.md](modules.md).

`jah format` formats `.rasta` files with four-space indentation, 100-column soft
wrapping, LF line endings, a final newline, and at most one consecutive blank line.
With no targets it formats the current directory recursively (skipping build and VCS
directories). By default it writes changed files in place; `--check` reports files that
need formatting and exits 1, and `--stdout`/`--print` prints one file's formatted source
without writing. `--indent N`, `--max-width N`, `--config FILE`, and `--no-config` are
also available. Comments, literals, and a leading shebang line are preserved.

Per-module defaults come from the nearest ancestor `.jahfmt`, `.jahfmt.kdl`, or
`jahfmt.kdl` file, or from a `format { ... }` block in the nearest `Jahfile`:

```kdl
format {
    indent 2
    max-width 80
    newline lf            // lf or crlf
    trailing-newline true
    max-blank-lines 1
}
```

Inline directives override from their line onward and are kept in the source:

```rasta
// jahfmt: indent=2, max-width=80
// jahfmt: off
fn     generated( ){  print(  1 )  }
// jahfmt: on
```

Precedence is defaults, then per-module config (or `--config`), then CLI flags, then
inline directives. `// jahfmt: off` preserves the raw layout until `// jahfmt: on`.
The formatter validates parsing and formatting is idempotent.

`jah test` runs an explicit test file, all `.rasta` files under `tests/`, or
`*_test.rasta` files elsewhere in the target directory. It prints `ok: <path>` per
passing file, `not ok: <path>` plus diagnostics for failures, and `irie: <n> tests passed`
on success. Assertions come from `std.test`. See [stdlib.md](stdlib.md).

`jah debug` starts the DAP debugger on stdin/stdout. It supports source breakpoints across
imported modules, `stopOnEntry`, `next`/`stepIn`/`stepOut`/`continue`, stack traces,
locals and captured closure state, expression evaluation, and panic/`Err` exception
filters. Both the VS Code extension and the IntelliJ plugin connect their native debugger
UI to `jah debug`. See [debugger.md](debugger.md).

`jah serve` starts `rasta-lsp` over stdio: diagnostics, semantic tokens (syntax coloring),
completion, hover, and definitions. See [lsp.md](lsp.md).

`jah release` prepares and publishes semantic releases: local `major`/`minor`/`patch`
with prompts, `version`/`list`, and noninteractive
`ci major|minor|patch|prepare|publish|cleanup`. The command mechanics, Git-derived
version rules, tag metadata, and CI protocol are documented in
[jah-release.md](jah-release.md). Rasta's own GitHub Release assets, platform archives,
installers, and artifact layouts are documented in [release.md](release.md).

## Jahfile — KDL

No XML. Manifest is KDL (`Jahfile` or `Jahfile.kdl`):

```kdl
// Jahfile — KDL. Blunt.
project {
    name "myapp"
    group-id "org.rasta"
    artifact-id "myapp"
    entry "src/main.rasta"
    description "One love"

    properties {
        flavor "ital"
    }

    dependencies {
        dependency "org.example:lib:1.2.3"
        dependency "org.example:tools" version="4.5.6" scope="test"
    }
}
```

Keys:

| Key | Default | Meaning |
|---|---|---|
| `name` | dir name | display name |
| `group-id` | `org.rasta` | Maven groupId |
| `artifact-id` | `name` | Maven artifactId |
| `version` | git-derived | tag `vX.Y.Z` → `X.Y.Z`; else short commit id (`-SNAPSHOT` dirty); no git → `0.0.0-SNAPSHOT`. Omit it for versionless |
| `packaging` | `jar` | Maven packaging |
| `entry` | `src/main.rasta` | what `jah run` runs |
| `description` | empty | Maven description |
| `properties { key "value" }` | — | extra Maven properties |
| `dependencies { dependency "g:a:v" }` | — | Maven deps; `version=`/`scope=` props |
| `format { ... }` | formatter defaults | Per-module `jah format` options |

`entry` maps to Maven property `rasta.entry`. `.mvn/` directory marks project root for
Maven 4 (`jah new` creates it).

KDL subset supported: `//` and `/* */` comments, strings with escapes, ints/floats/bools,
bare args, `key=value` props, `{ children }`. Raw `#"..."#` strings not yet — error says so.

## Maven 4 inside

jah does not shell out to `mvn`. It embeds Maven 4 (`MavenCling`, `maven-embedder`
`4.0.0-rc-7`) in-process.

KDL support = Maven 4 **`ModelParser` SPI** extension:

- `rasta.jah.maven.KdlModelParser implements org.apache.maven.api.spi.ModelParser`
- registered on Maven 4 DI index `META-INF/maven/org.apache.maven.api.di.Inject`
  and ServiceLoader
- `locate()` finds `Jahfile`/`Jahfile.kdl`; `parse()` turns KDL into `org.apache.maven.api.model.Model`
- Maven 4 then does normal Maven things: effective model, deps, plugins, lifecycle

So `jah build validate`, `jah build help:effective-pom`, `jah build package` all run on
Maven 4 reading KDL. `jah build` default = `package`. Args after `build` pass straight to
Maven 4. First plugin-using build may download Maven plugins from Central; `validate` is instant.

Maven 3.9 only **bootstraps jah itself** from source (`mvn package`). That is the bootstrap
exception. Runtime build tool is Maven 4.

## Versionless artifacts

Built jars have fixed names, no version: `rasta-cli/target/rasta.jar`,
`jah/target/jah.jar`, `rasta-lang/target/rasta-lang.jar`,
`rasta-lsp/target/rasta-lsp.jar`. POMs carry placeholder `0.0.0-SNAPSHOT`.

Version comes from git tags via [qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension)
configured in `.mvn/extensions.xml` + `.mvn/maven-git-versioning-extension.xml`:

- tag `vX.Y.Z` → Maven version `X.Y.Z` (released)
- branch commit → short commit id (`-SNAPSHOT` if dirty)
- no git repo → stays `0.0.0-SNAPSHOT`

Rasta app KDL `version` key, when omitted, uses the same git rule (tag → short commit → placeholder).
Release = tag. No version edits in POMs or Jahfiles. No version in artifact filenames.
See [jah-release.md](jah-release.md#versioning) for the versioning and release protocol.

## Modules (bootstrap, Maven 3)

| Module | Executable? | Notes |
|---|---|---|
| `rasta-lang` | library | Truffle language engine. Shaded into CLIs. |
| `rasta-cli` | yes | Language interpreter CLI (`rasta`): direct file execution; native executable via `scripts/build_native.rasta`. |
| `rasta-lsp` | library | LSP server. Started by `jah serve`; shaded into jah; also built as native `rasta-lsp`. |
| `rasta-vscode` | extension | VS Code extension packaged as `.vsix` by `scripts/package_vsix.rasta`; speaks LSP to `jah serve` and DAP to `jah debug`. |
| `rasta-intellij` | plugin | IntelliJ IDEA plugin using platform LSP/DAP; packaged as `.zip` by `scripts/build_intellij.rasta`. |
| `asdf-rasta` | plugin | asdf plugin scripts; packaged by `scripts/package_asdf.rasta`. |
| `jah` | yes | project and build tool CLI: run, check, test, format, new, build, serve, debug, release; embeds Maven 4, `rasta-lang`, `rasta-lsp`; native executable via `scripts/build_native.rasta` |

Each executable gets a module and a launcher in `bin/` for source checkouts. Add a new
executable = new module + `bin/` launcher + entry in `scripts/build_native.rasta`. `mvn -q
package` builds all jars; `mvn test` runs all tests. `bin/rasta scripts/build_native.rasta`
builds native executables for the host platform into `build/native/<os>-<arch>/bin/`
using a GraalVM JDK 25 or newer with `native-image` on `PATH` (plus `javac` and `mvn`).

## Roadmap

The living plan is [roadmap.md](roadmap.md). Near-term tooling work includes dependency
editing in KDL (`jah add` with a lockfile), publishing to a package registry, and a
future JVM bytecode backend for compiled application jars. `jah test`, release management,
the LSP server, the DAP debugger, and native executables are implemented.
