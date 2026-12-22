# Building from source

This guide covers building Rasta from a git checkout, deploying a local `dev` version,
building native executables, and packaging a local platform archive. For installing an
official release, see the latest-release instructions in [README.md](../README.md#installation).
Versioning and `jah release` are documented in [jah-release.md](jah-release.md); Rasta's
published artifacts and CI pipeline are documented in [release.md](release.md).

## Requirements

- [JDK 25](https://openjdk.org/projects/jdk/25/) or newer with `java` and `javac` on
  `PATH`.
- [Maven](https://maven.apache.org/) 3.9 or newer on `PATH` for the bootstrap build.
- For native executables, [GraalVM](https://www.graalvm.org/) JDK 25 or newer with
  [`native-image`](https://www.graalvm.org/latest/reference-manual/native-image/),
  `java`, `javac`, and `mvn` on `PATH`.

Rasta does not require or invoke a version manager. Its launch scripts and build scripts
check the JDK on `PATH` and exit with a clear message when it is missing or older than
JDK 25.

## Bootstrap build

The Maven build compiles every module, runs the test suite, and writes versionless jars
under each module's `target/` directory. The launchers in `bin/` find those jars relative
to the checkout:

```sh
git clone https://github.com/fralalonde/rasta.git
cd rasta
mvn -q package
bin/rasta version
bin/jah version
```

Run the test suite with:

```sh
mvn test
```

Maven compiles all modules and tests with javac lint warnings promoted to errors
(`-Xlint:all` and `-Werror`). The annotation-processing lint category is excluded because
Truffle marker annotations are intentionally unclaimed; individual compatibility
overrides suppress only specific unavoidable warnings. The IntelliJ plugin build likewise
compiles with `-Xlint:all` and `-Werror` (excluding annotation-processing lint).

The repository's Rasta scripts begin with `#!/usr/bin/env rasta`. With `bin/` on `PATH`
they can run directly (`./scripts/package_asdf.rasta --help`); `bin/rasta scripts/...`
also works without changing `PATH`.

To use `rasta` and `jah` from any directory, add the checkout's `bin/`
directory to your `PATH`:

```sh
export PATH="/absolute/path/to/rasta/bin:$PATH"
```

Put that line in your shell profile (`~/.bashrc`, `~/.zshrc`, or the equivalent) to keep
it across sessions, then verify:

```sh
rasta version
jah version
```

`bin/rasta` and `bin/jah` prefer a built native executable under
`build/native/<os>-<arch>/bin/` automatically. Set `RASTA_USE_JVM=1` to force the JVM
launcher and pass JVM options through `RASTA_JAVA_OPTS`; the JVM launcher uses `java`
from `PATH` (or `JAVA` when set) and verifies it is JDK 25 or newer before starting.
Native `rasta file.rasta` starts in about 2–4 ms versus about 0.4–0.55 s through the JVM
fallback.

## Local development install

From the repository root, build the working tree and deploy it as the dedicated `dev`
version beside regular release installs:

```sh
./scripts/install-dev.sh
```

On Windows PowerShell:

```powershell
./scripts/install-dev.ps1
```

This builds the native executables, packages the working tree, replaces the existing
`dev` version directory, refreshes `current`, and sits alongside tagged versions.
`--skip-build` reuses existing Maven and native artifacts; `--no-activate` keeps
`current` on its present version.

Development versions live under the same versioned layout as releases:

```text
${RASTA_HOME:-$HOME/.rasta}/dev
```

## Native executables

Build native executables for the host platform after the bootstrap build:

```sh
bin/rasta scripts/build_native.rasta
bin/rasta scripts/smoke_native.rasta
```

`scripts/build_native.rasta` checks the tools on `PATH`: `java` must be a GraalVM JDK 25
or newer, and `native-image`, `javac`, and (unless `--skip-maven`) `mvn` must be
available. It prints clear installation guidance and exits nonzero when a required tool
is missing or the JDK is unacceptable. No version manager is consulted. Local builds
target the host operating system and architecture and write `rasta`, `jah`, and
`rasta-lsp` (`.exe` on Windows) under `build/native/<os>-<arch>/bin/`. Native Image links against the host
toolchain, so CI builds each platform on its own runner. The build compiles fresh classes
and rebuilds each module's runtime classpath with `mvn compile dependency:build-classpath`
instead of repackaging jars, so it also works on Windows when `bin/rasta` is running from
the JVM launcher's open `rasta-cli/target/rasta.jar`. Run `mvn package` (as
`scripts/install-dev.sh`/`.ps1` do) when refreshed module jars are needed for packaging.
The build uses the unshaded runtime classpath, initializes the generated Truffle language
provider at build time, and carries reachability metadata under each module's
`META-INF/native-image/`.

## Toolchain layout

| Module | Purpose | Artifact |
|---|---|---|
| `rasta-lang/` | [Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/) language engine | `rasta-lang/target/rasta-lang.jar`, native metadata |
| `rasta-cli/` | Language interpreter CLI (`rasta`): files, `-c`/`--command`, stdin REPL | `rasta-cli/target/rasta.jar`, native `rasta` executable |
| `rasta-lsp/` | Language server for `jah serve` | `rasta-lsp/target/rasta-lsp.jar`, native `rasta-lsp` executable |
| `rasta-vscode/` | VS Code extension using the LSP server and DAP debugger | packaged `.vsix`, archive support files |
| `rasta-intellij/` | IntelliJ IDEA plugin using platform LSP and DAP APIs | packaged `.zip`, archive support files |
| `asdf-rasta/` | asdf plugin for installing Rasta releases | packaged `asdf-rasta-<version>.zip`, archive support files |
| `jah/` | Project and build tool CLI: run, check, test, build, LSP/DAP, release | `jah/target/jah.jar`, native `jah` executable |
| `examples/` | Runnable programs, from small to substantial | — |
| `handbook/` | The Rasta Handbook (mdBook sources) | — |
| `doc/` | Reference and design notes | — |

Jars are versionless and keep stable filenames. Native executable builds use
[GraalVM Native Image](https://www.graalvm.org/latest/reference-manual/native-image/) and
write tools to `build/native/<os>-<arch>/bin/`; release archives bundle those executables
with library jars, documentation, the handbook, examples, and editor packages. Version
comes from [git tags](https://git-scm.com/book/en/v2/Git-Basics-Tagging) through
[qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension):

- A tag `vX.Y.Z` produces release version `X.Y.Z`.
- Other commits use the short commit id, with `-SNAPSHOT` on a dirty tree.
- A repository before its first commit uses `0.0.0-SNAPSHOT`.

Releases happen by tagging, so POM files stay untouched. The bootstrap build uses
[Maven 3](https://maven.apache.org/). `jah` embeds [Maven 4](https://maven.apache.org/)
([MavenCling](https://github.com/apache/maven)) and reads KDL `Jahfile` through a Maven
4 `ModelParser` [SPI](https://en.wikipedia.org/wiki/Service_provider_interface)
extension. Maven 3 builds jah, and jah builds Rasta applications.

## Packaging a local archive

After the bootstrap build and native executable build, package the current platform
archive into `dist/`:

```sh
bin/rasta scripts/package_dist.rasta vX.Y.Z dist
```

The archive layout and platform packaging details are in
[release.md](release.md#archives). Editor and plugin packages are produced separately by
`scripts/package_vsix.rasta`, `scripts/build_intellij.rasta`, and `scripts/package_asdf.rasta`;
see [editors.md](editors.md) and [asdf.md](asdf.md).
