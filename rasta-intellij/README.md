# Rasta for IntelliJ IDEA

Native IntelliJ plugin for the Rasta language, matching and extending the VS Code
extension. It uses the platform's built-in LSP and DAP support and packages directly with javac and jar.

## Features

- Rasta file type (`.rasta`), syntax highlighting, block/line comments, and editor icon.
- LSP via `jah serve`: module-graph diagnostics, completion, hover documentation,
  Ctrl-click go to definition, and semantic tokens.
- Run action (`Run Rasta File`) and Run configuration for `jah run`.
- Native DAP debugging via `jah debug`: source breakpoints across modules, step
  in/over/out, continue, pause, stack frames, scopes/locals including captured closure
  state, expression evaluation, and panic/`Err` filters.
- Settings under **Settings | Tools | Rasta** for the `jah` command used by LSP, run,
  and debug, plus default `stopOnEntry`, `stopOnPanic`, and `stopOnErr` options.

## Install

Download `rasta-intellij-<version>.zip` from the latest Rasta release and use
**Settings | Plugins | Install Plugin from Disk...**. The release package targets
IntelliJ IDEA Ultimate 2026.2 or newer (`since-build 262`) and uses the current platform DAP
launch API. Build against an IntelliJ IDEA Ultimate 2024.3 SDK to produce the legacy variant
(`since-build 243`).

Build the plugin locally from the repository root:

```sh
bin/rasta scripts/build_intellij.rasta vX.Y.Z dist
```

Set `INTELLIJ_HOME` (or `IDEA_HOME`) to an IntelliJ installation when the SDK sits outside
a standard local path. The build script compiles `rasta-intellij/src/main/java` against
the IDE libraries, packages `META-INF/plugin.xml` and classes into
`rasta-intellij.jar`, and produces the installable plugin zip.

## Documentation and license

Full editor setup and debugging notes live in [doc/editors.md](../doc/editors.md).
Rasta is distributed under the GNU General Public License v3.0 or later; see the
repository's [LICENSE](../LICENSE).
