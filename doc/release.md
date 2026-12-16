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

## CI pipeline and release assets

`.github/workflows/ci.yml` is complementary to local releases and follows the same
release-plan protocol as the local flow:

- Triggers: pushes to any branch, pull requests, and `workflow_dispatch`. A release push
  carries the branch and tag together; the branch starts the pipeline.
- Stages:
  1. Checkout full history and set up JDK 25.
  2. Build a bootstrap `jah` CLI.
  3. `jah release ci prepare` selects or prepares the version and exposes
     `release` / `version` step outputs.
  4. `mvn verify` runs tests and rebuilds versioned manifests.
  5. Extension checks, example smoke runs, and `jah new` / `jah build validate` smoke.
  6. `scripts/package-dist.sh <version> dist` builds versioned `.zip` archives and
     `SHA256SUMS`.
  7. Upload workflow artifacts for every run.
  8. `jah release ci publish` publishes prepared tags when `release=true`.
  9. `gh release create` / `gh release upload --clobber` attaches the archives and
     checksums to the GitHub Release for the version. Local releases reuse their already
     published immutable tag; automatic default-branch patch releases create the tag
     first.
  10. On failure or cancellation with a prepared tag, `jah release ci cleanup || true`
      rolls back only this attempt's unpublished local tag.

### Archives

`scripts/package-dist.sh <version> [outdir]` requires built jars (`mvn package`) and
`zip` / `sha256sum`. Version labels are included in filenames; `+` becomes `-` for
snapshot versions.

| Archive | Layout |
|---|---|
| `rasta-<safe-version>.zip` | `rasta-<safe-version>/bin/{jah,rastac}`, `lib/{jah,rastac,rasta-lang,rasta-lsp}.jar`, `doc/`, `examples/`, `README.md`, `Jahfile`, `VERSION` |
| `jah-<safe-version>.zip` | `jah-<safe-version>/bin/jah`, `lib/jah.jar`, `README.md`, `VERSION` |
| `rastac-<safe-version>.zip` | `rastac-<safe-version>/bin/rastac`, `lib/rastac.jar`, `README.md`, `VERSION` |
| `rasta-lang-<safe-version>.zip` | `rasta-lang-<safe-version>/lib/rasta-lang.jar`, `README.md`, `VERSION` |
| `rasta-lsp-<safe-version>.zip` | `rasta-lsp-<safe-version>/lib/rasta-lsp.jar`, `README.md`, `VERSION` |
| `rasta-vscode-<safe-version>.zip` | `rasta-vscode-<safe-version>/` extension files, `README.md`, `VERSION` |
| `SHA256SUMS` | SHA-256 checksums for all archives |

The `bin/jah` and `bin/rastac` launchers resolve both source-checkout jars and release
archive `lib/` jars. Installation and update steps are in the root README.

## Implementation

- `jah/src/main/java/rasta/jah/Release.java` — release engine.
- `jah/src/main/java/rasta/jah/ReleaseCli.java` — option parsing, help text, exit codes
  (0 success, 1 release error, 2 argument error).
- `scripts/package-dist.sh` — versioned zip archives and checksums.
- `.github/workflows/ci.yml` — release-aware CI pipeline.
- Tests: `jah/src/test/java/rasta/jah/ReleaseTest.java` covers options/help, version/list,
  CI prepare/plan/cleanup, publish atomic tags + idempotence, prompt flows, and a full
  `--push` run with a stubbed `gh`.
