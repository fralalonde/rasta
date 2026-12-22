# Rasta releases and artifacts

This document describes Rasta's own published releases: GitHub Release assets, platform
archive layouts, installers, editor and tooling packages, checksums, and the CI pipeline
that builds and publishes them. For `jah`'s Git-derived versioning and `jah release`
command mechanics, see [jah-release.md](jah-release.md). For building from source and
local packaging, see [build.md](build.md).

## Release assets

Every [GitHub Release](https://github.com/fralalonde/rasta/releases) attaches one
versioned archive per platform along with editor and tooling packages:

| Asset | Contents |
|---|---|
| `rasta-<version>-<os>-<arch>.zip` | Native `bin/rasta`, `bin/jah`, and `bin/rasta-lsp` (`.exe` on Windows), `lib/*.jar`, `doc/`, `handbook/`, `examples/`, `rasta-vscode-<X.Y.Z>.vsix`, `rasta-vscode/` extension sources, `asdf-rasta/`, `README.md`, `LICENSE`, `Jahfile`, and `VERSION`; the Linux archive also embeds `rasta-intellij-<X.Y.Z>.zip` |
| `install.sh` / `install.ps1` | Release installers for POSIX shells and Windows PowerShell |
| `rasta-vscode-<X.Y.Z>.vsix` | Standard [VS Code](https://code.visualstudio.com/) extension package with LSP features and DAP debugging, installable with `code --install-extension` |
| `rasta-intellij-<X.Y.Z>.zip` | IntelliJ IDEA plugin with syntax, LSP diagnostics/completion/hover/definition/semantic tokens, Run action, and native DAP debugging |
| `asdf-rasta-<X.Y.Z>.zip` | asdf plugin scripts for installing official Rasta releases |
| `SHA256SUMS` | [SHA-256](https://en.wikipedia.org/wiki/SHA-2) checksums for every platform archive and editor/tooling package |

Platform labels use the operating system and architecture, such as `linux-x86_64`,
`macos-arm64`, and `windows-x86_64`. Snapshot archives replace `+` in the version with
`-` for the filename. The `VERSION` file inside each archive records the full version.
Verify downloads with:

```sh
sha256sum -c SHA256SUMS
```

The release version itself is derived from Git tags and published by the `jah release`
protocol; see [jah-release.md](jah-release.md#versioning).

Rasta is distributed under the GNU General Public License v3.0 or later; see
[LICENSE](../LICENSE). The platform archives include the same license file.

## CI pipeline

`.github/workflows/ci.yml` builds the release artifacts and publishes the GitHub Release.
It follows the release-plan protocol documented in [jah-release.md](jah-release.md):

- Triggers: pushes to any branch, pull requests, and `workflow_dispatch`. A release push
  carries the branch and tag together; the branch starts the pipeline. Local releases can
  dispatch the workflow with a `version` input so the run title is `Build vX.Y.Z`; push
  and PR runs are titled with their branch/commit or PR, and dispatching a tag ref uses
  the tag name.
- Native builds are split by platform:
  1. `build-linux` runs in an Ubuntu 24.04 container, installs Maven, tests the toolchain,
     checks extension sources, runs bootstrap and `jah new` smoke checks, builds native
     executables, and packages the Linux archive.
  2. `build-macos` runs on a macOS runner, builds native executables with GraalVM Native
     Image, smoke-tests them, and packages the macOS archive.
  3. `build-windows` runs on a Windows runner with MSVC build tools, builds native
     executables with GraalVM Native Image, smoke-tests them, and packages the Windows
     archive.
  Each build job installs GraalVM through `graalvm/setup-graalvm`, builds a bootstrap
  `jah` CLI, runs `jah release ci prepare` to materialize the same local release version,
  and uploads its single platform zip. The Linux job also runs
  `bin/rasta scripts/package_vsix.rasta "$VERSION" dist`, `scripts/build_intellij.rasta` against
  the cached/downloaded IntelliJ SDK, and `scripts/package_asdf.rasta`, producing
  `rasta-vscode-<X.Y.Z>.vsix`, `rasta-intellij-<X.Y.Z>.zip`, and
  `asdf-rasta-<X.Y.Z>.zip`; `scripts/package_dist.rasta` builds the VSIX for every platform
  archive and embeds the IntelliJ plugin zip in the Linux archive. The macOS and Windows
  jobs package their platform archives directly.
- `publish` runs on Ubuntu after all platform builds succeed. It builds the bootstrap
  CLI, runs `jah release ci prepare`, verifies every platform job reported the same
  version, downloads all platform zips, writes one shared `SHA256SUMS`, and then:
  1. Runs `jah release ci publish` when `release=true`, publishing prepared tags.
  2. Creates or updates the GitHub Release and attaches `dist/*.zip`,
     `dist/*.vsix`, `SHA256SUMS`, `install.sh`, and `install.ps1` (the `dist/*.zip` glob
     includes platform archives, the IntelliJ plugin zip, and the asdf plugin zip).
  3. On failure or cancellation with a prepared tag, runs
     `bin/jah release ci cleanup || true` to roll back this attempt's unpublished local
     tag.
- On a local release whose immutable tag is already published, `jah release ci prepare`
  reports the existing tag and the publish job still uploads the platform archives to its
  GitHub Release.

### Release installers

Every release publishes `install.sh` and `install.ps1` next to the platform archives,
so the README one-liners install the latest release directly:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh
```

```powershell
irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1 | iex
```

Both installers download the platform archive and `SHA256SUMS`, verify the checksum,
and install into a per-version directory under `${RASTA_HOME:-$HOME/.rasta}/<version>`.
Reinstalling an existing version replaces that version's files; other versions remain.
The installer updates the `current`/`default` links and configures the shell profile
(`bash`, `zsh`, `fish`, `nushell`, or PowerShell) with the stable `current/bin` path.
Open a new shell after installing, then verify the tools:

```sh
rasta version
jah version
```

Install a specific release or leave your shell profile unchanged:

```sh
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --version vX.Y.Z
curl -fsSL https://github.com/fralalonde/rasta/releases/latest/download/install.sh | sh -s -- --no-modify-shell
```

PowerShell accepts the same options:

```powershell
& ([scriptblock]::Create((irm https://github.com/fralalonde/rasta/releases/latest/download/install.ps1))) -Version vX.Y.Z
```

For local development, `scripts/install-dev.sh` (or `scripts/install-dev.ps1` in
PowerShell) runs from the repository root, builds the working tree, packages it, and
deploys it as the dedicated `dev` version beside regular release installs. The toolchain
manager sees `dev` like any other version. `--skip-build` reuses existing artifacts and
`--no-activate` leaves `current` unchanged.

### Native executables

`scripts/build_native.rasta` builds `rasta`, `jah`, and `rasta-lsp` for the host
platform with GraalVM `native-image`. Release jobs build those executables on their target
platform before packaging because Native Image links against the host toolchain. See
[build.md](build.md#native-executables) for local requirements, commands, and the
reachability metadata carried by the build.

### Archives

`scripts/package_dist.rasta <version> [outdir]` (also reachable through the POSIX shim
`scripts/package-dist.sh`) requires built native executables for the current platform and
built jars (`mvn package`). It detects the host platform and writes one versioned zip and
updates `outdir/SHA256SUMS`:

| Archive | Layout |
|---|---|
| `rasta-<safe-version>-<os>-<arch>.zip` | `rasta-<safe-version>-<os>-<arch>/bin/{rasta,jah,rasta-lsp}` (`.exe` on Windows), `lib/{rasta,jah,rasta-lang,rasta-lsp}.jar`, `doc/`, `handbook/`, `examples/`, `rasta-vscode/`, `rasta-vscode-<X.Y.Z>.vsix`, `asdf-rasta/`, `README.md`, `LICENSE`, `Jahfile`, `VERSION`; the Linux archive also embeds `rasta-intellij-<X.Y.Z>.zip` |
| `SHA256SUMS` | SHA-256 checksums for the platform archives and editor/tooling packages in the output directory |

Platform labels are `linux`/`macos`/`windows` plus `x86_64`/`arm64`, for example
`linux-x86_64` or `macos-arm64`. Version labels are included in filenames; `+` becomes `-`
for snapshot versions. Each archive carries the version of every tool plus the library
jars, documentation, the handbook, examples, VS Code extension sources and `.vsix`, the
IntelliJ plugin zip when built, the asdf plugin tree, and the GPL license.
CI combines the platform archives and editor/tooling packages from its split jobs and
regenerates one shared `SHA256SUMS` before attaching them to the GitHub Release.

## Implementation

- `scripts/install.sh` / `scripts/install.ps1` — POSIX and PowerShell release installers.
- `scripts/install-dev.sh` / `scripts/install-dev.ps1` — build the checkout and deploy the
  dedicated `dev` version.
- `scripts/build_native.rasta` — GraalVM Native Image build for the host platform.
- `scripts/smoke_native.rasta` — native executable smoke checks (examples, Java FFI, LSP,
  `jah new`, embedded Maven `validate`).
- `scripts/package_vsix.rasta` — standard VS Code `.vsix` package with release version.
- `scripts/build_intellij.rasta` / `scripts/fetch_intellij_sdk.rasta` — compile the IntelliJ
  plugin against platform libraries and package the installable zip without Gradle.
- `scripts/package_asdf.rasta` — package the asdf plugin scripts as a release asset.
- `scripts/package_dist.rasta` / `scripts/package-dist.sh` — one versioned platform zip,
  support files, libraries, embedded VSIX, the handbook, the GPL license, and checksums.
- `.github/workflows/ci.yml` — release-aware CI pipeline with split Linux/macOS/Windows
  native builds and shared publish job.
- `rasta-lang/src/main/resources/META-INF/native-image/` and
  `jah/src/main/resources/META-INF/native-image/` — Native Image reachability metadata.
