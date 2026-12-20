# Release

`jah release` prepares and publishes semantic releases with the same commands, options,
prompts, tag rules, release plan, and CI protocol as the reference release script.

## Commands

```sh
jah release major [--push|-y|--yes]
jah release minor [--push|-y|--yes]
jah release patch [--push|-y|--yes]
jah release version
jah release list

jah release ci major|minor|patch
jah release ci prepare
jah release ci publish
jah release ci cleanup
```

- **Local releases** (`major` / `minor` / `patch`):
  - Synchronize tags with the remote before selecting the next version.
  - Show uncommitted changes and offer to `git add -A` plus commit them as
    `Release vX.Y.Z`. Declining aborts.
  - Ask before pushing the branch and version tag. `--push`, `-y`, and `--yes` skip the
    push prompt while keeping the commit prompt. Prompts default to no.
  - Pushing the tag commits the version. A cancelled release rolls back any unpublished
    provisional tag.
  - With `--push`, atomically publish tags and branch, print the GitHub Actions run URL,
    and follow the single pipeline run to completion.
- **`version`**: local Git only. Exact `vMAJOR.MINOR.PATCH` tag at HEAD, otherwise
  `vMAJOR.MINOR+SHORT7` from the highest local tag, starting at `v0.0`.
- **`list`**: local `vMAJOR.MINOR.PATCH` tags in descending order. Empty message:
  `No release tags found.`
- **`ci`** commands are noninteractive:
  - `major|minor|patch`: prepare the next version on HEAD and write the release plan.
  - `prepare`: select the version from the GitHub event.
    - Tag event: reuse or validate the pushed `vX.Y.Z` tag.
    - Default branch (`master` or `main`): prepare the next patch.
    - Other branches: output `release=false` and the derived version.
    - Prints `release=<bool>` and `version=<version>` and appends them to `GITHUB_OUTPUT`.
  - `publish`: after tests succeed (`GITHUB_ACTIONS=true`, `PIPELINE_SUCCESS=true`),
    atomically push the version tag and `release-current` with optimistic leases, then
    synchronize tags. Reuses an already published immutable tag.
  - `cleanup`: remove only the local unpublished tag owned by this attempt and roll the
    plan back; exits nonzero with `Cleaning up an unsuccessful release.`

## Tags and release plan

- Annotated tags carry stable metadata:
  `Release vX.Y.Z` / `Version: vX.Y.Z` / `Commit: <sha>`.
- `release-current` is an annotated pointer lock; its `Version:` field contributes the
  base version for future increments. One shared pointer coordinates releases.
- Plan file: `<git-dir>/release-plan` (INI section `[release]`), fields: `tag`, `oid`,
  `commit`, `base`, `lock`, `existing`, `owned`, `increment`, `publicationstarted`.
- Tag committer identity is fixed (`Rasta releases <releases@rasta.invalid>`) with the
  commit timestamp for reproducible tag objects.
- Version tags are immutable. Conflicts fail and clean up the attempt's unpublished tag.

## Environment

| Variable | Meaning |
|---|---|
| `RELEASE_REMOTE` | Git remote, default `origin` |
| `GITHUB_ACTIONS` | Enables CI behavior (`true`) |
| `CI` | Also activates noninteractive CI mode (`true`, `1`, `yes`) |
| `PIPELINE_SUCCESS` | Required for `ci publish` (`true`) |
| `GITHUB_OUTPUT` | File to append `release=` / `version=` lines |
| `GITHUB_REF_TYPE`, `GITHUB_REF_NAME` | Select `ci prepare` behavior |
| `GH_PROMPT_DISABLED`, `GIT_TERMINAL_PROMPT` | Set to `1` / `0` in CI mode |

## Repository specifics

- Pipeline workflow: `ci.yml`.
- Tagger: `Rasta releases <releases@rasta.invalid>`.
- `ci prepare` treats both `main` and `master` as default branches.
- Requires Git; `--push` and CI `publish` also require authenticated GitHub CLI (`gh`).

## Release assets

Every [GitHub Release](https://github.com/fralalonde/rasta/releases) attaches one
versioned archive per platform along with editor and tooling packages:

| Asset | Contents |
|---|---|
| `rasta-<version>-<os>-<arch>.zip` | Native `bin/rasta`, `bin/jah`, `bin/rastac`, and `bin/rasta-lsp` (`.exe` on Windows), `lib/*.jar`, `doc/`, `handbook/`, `examples/`, `rasta-vscode-<X.Y.Z>.vsix`, `rasta-vscode/` extension sources, `asdf-rasta/`, `README.md`, `LICENSE`, `Jahfile`, and `VERSION`; the Linux archive also embeds `rasta-intellij-<X.Y.Z>.zip` |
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

Rasta is distributed under the GNU General Public License v3.0 or later; see
[LICENSE](../LICENSE). The platform archives include the same license file.

## CI pipeline and release assets

`.github/workflows/ci.yml` is complementary to local releases and follows the same
release-plan protocol as the local flow:

- Triggers: pushes to any branch, pull requests, and `workflow_dispatch`. A release push
  carries the branch and tag together; the branch starts the pipeline.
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
  `python3 scripts/package_vsix.py "$VERSION" dist`, `scripts/build_intellij.py` against
  the cached/downloaded IntelliJ SDK, and `scripts/package_asdf.py`, producing
  `rasta-vscode-<X.Y.Z>.vsix`, `rasta-intellij-<X.Y.Z>.zip`, and
  `asdf-rasta-<X.Y.Z>.zip`; `scripts/package_dist.py` builds the VSIX for every platform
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
and install into a per-version directory under `${RASTA_HOME:-${RSDK_HOME:-$HOME/.rsdk}/tools/rasta}/<version>`.
Reinstalling an existing version replaces that version's files; other versions remain.
The installer updates the `current`/`default` links and configures the shell profile
(`bash`, `zsh`, `fish`, `nushell`, or PowerShell) with the stable `current/bin` path.
The versioned layout matches rsdk tool directories, so rsdk toolchain listings see each
Rasta release alongside its other tools.

For local development, `scripts/install-dev.sh` (or `scripts/install-dev.ps1` in
PowerShell) runs from the repository root, builds
the working tree, packages it, and deploys it as the dedicated `dev` version beside
regular release installs. The toolchain manager sees `dev` like any other version.
`--skip-build` reuses existing artifacts and `--no-activate` leaves `current` unchanged.

### Native executables

`scripts/build_native.py` builds `rasta`, `jah`, `rastac`, and `rasta-lsp` for the host
platform with GraalVM `native-image`. Release jobs build those executables on their target
platform before packaging because Native Image links against the host toolchain. See
[build.md](build.md#native-executables) for local requirements, commands, and the
reachability metadata carried by the build.

### Archives

`scripts/package_dist.py <version> [outdir]` (also reachable through the POSIX shim
`scripts/package-dist.sh`) requires built native executables for the current platform and
built jars (`mvn package`). It detects the host platform and writes one versioned zip and
updates `outdir/SHA256SUMS`:

| Archive | Layout |
|---|---|
| `rasta-<safe-version>-<os>-<arch>.zip` | `rasta-<safe-version>-<os>-<arch>/bin/{rasta,jah,rastac,rasta-lsp}` (`.exe` on Windows), `lib/{rasta,jah,rastac,rasta-lang,rasta-lsp}.jar`, `doc/`, `handbook/`, `examples/`, `rasta-vscode/`, `rasta-vscode-<X.Y.Z>.vsix`, `asdf-rasta/`, `README.md`, `LICENSE`, `Jahfile`, `VERSION`; the Linux archive also embeds `rasta-intellij-<X.Y.Z>.zip` |
| `SHA256SUMS` | SHA-256 checksums for the platform archives and editor/tooling packages in the output directory |

Platform labels are `linux`/`macos`/`windows` plus `x86_64`/`arm64`, for example
`linux-x86_64` or `macos-arm64`. Version labels are included in filenames; `+` becomes `-`
for snapshot versions. Each archive carries the version of every tool plus the library
jars, documentation, the handbook, examples, VS Code extension sources and `.vsix`, the
IntelliJ plugin zip when built, the asdf plugin tree, and the GPL license.
CI combines the platform archives and editor/tooling packages from its split jobs and
regenerates one shared `SHA256SUMS` before attaching them to the GitHub Release.

## Implementation

- `jah/src/main/java/rasta/jah/Release.java` — release engine.
- `jah/src/main/java/rasta/jah/ReleaseCli.java` — option parsing, help text, exit codes
  (0 success, 1 release error, 2 argument error).
- `scripts/install.sh` / `scripts/install.ps1` — POSIX and PowerShell release installers.
- `scripts/install-dev.sh` / `scripts/install-dev.ps1` — build the checkout and deploy the dedicated `dev` version.
- `scripts/build_native.py` — GraalVM Native Image build for the host platform.
- `scripts/smoke_native.py` — native executable smoke checks (examples, Java FFI, LSP,
  `jah new`, embedded Maven `validate`).
- `scripts/package_vsix.py` — standard VS Code `.vsix` package with release version.
- `scripts/build_intellij.py` / `scripts/fetch_intellij_sdk.py` — compile the IntelliJ
  plugin against platform libraries and package the installable zip without Gradle.
- `scripts/package_asdf.py` — package the asdf plugin scripts as a release asset.
- `scripts/package_dist.py` / `scripts/package-dist.sh` — one versioned platform zip,
  support files, libraries, embedded VSIX, and checksums.
- `.github/workflows/ci.yml` — release-aware CI pipeline with split Linux/macOS/Windows
  native builds and shared publish job.
- `rasta-lang/src/main/resources/META-INF/native-image/` and
  `jah/src/main/resources/META-INF/native-image/` — Native Image reachability metadata.
- Tests: `jah/src/test/java/rasta/jah/ReleaseTest.java` covers options/help, version/list,
  CI prepare/plan/cleanup, publish atomic tags + idempotence, prompt flows, and a full
  `--push` run with a stubbed `gh`.
