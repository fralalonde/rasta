# `jah` versioning and release

`jah` derives project versions from Git and provides `jah release` to prepare, tag, and
publish semantic releases. This document covers version derivation, local and CI
commands, tag and release-plan rules, environment variables, and the release engine. For
Rasta's own downloadable release artifacts, archive layouts, and installers, see
[release.md](release.md).

## Versioning

Rasta keeps artifacts versionless until a Git tag supplies the release version. Versions
come from Git tags rather than edits to POM files or project manifests:

- In Maven builds, versionless jars use the version from
  [qoomon/maven-git-versioning-extension](https://github.com/qoomon/maven-git-versioning-extension)
  configured in `.mvn/extensions.xml` and `.mvn/maven-git-versioning-extension.xml`:
  - A tag `vX.Y.Z` produces release version `X.Y.Z`.
  - Other commits use the short commit id, with `-SNAPSHOT` on a dirty tree.
  - A repository before its first commit uses `0.0.0-SNAPSHOT`.
- In a KDL `Jahfile`, the optional `version` key follows the same Git rule when omitted:
  a `vX.Y.Z` tag gives `X.Y.Z`, otherwise the short commit id (with `-SNAPSHOT` when
  dirty), or `0.0.0-SNAPSHOT` outside a Git repository. Omit the key for versionless
  projects.
- `jah release version` reads local Git only. It reports an exact
  `vMAJOR.MINOR.PATCH` tag at HEAD; otherwise it reports
  `vMAJOR.MINOR+SHORT7` from the highest local tag, starting at `v0.0`.
- `jah release list` lists local `vMAJOR.MINOR.PATCH` tags in descending order. When no
  release tags exist, it prints `No release tags found.`

Version tags are immutable. Release builds use the tag version in artifact names and
manifest versions while leaving POM and `Jahfile` version fields untouched.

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

- Pipeline workflow: `.github/workflows/ci.yml`.
- Tagger: `Rasta releases <releases@rasta.invalid>`.
- `ci prepare` treats both `main` and `master` as default branches.
- Requires Git; `--push` and CI `publish` also require authenticated GitHub CLI (`gh`).

Rasta's CI jobs call `jah release ci prepare` and `jah release ci publish` as part of
building and publishing platform archives and editor packages. The artifacts, archive
layouts, and publish job steps are documented in [release.md](release.md#ci-pipeline).

## Implementation

- `jah/src/main/java/rasta/jah/Release.java` — release engine: version selection, release
  plan, tags, prompts, and publication protocol.
- `jah/src/main/java/rasta/jah/ReleaseCli.java` — option parsing, help text, and exit codes
  (0 success, 1 release error, 2 argument error).
- Tests: `jah/src/test/java/rasta/jah/ReleaseTest.java` covers options/help, version/list,
  CI prepare/plan/cleanup, publish atomic tags and idempotence, prompt flows, and a full
  `--push` run with a stubbed `gh`.
