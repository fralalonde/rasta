# Editors and debugging

Rasta ships editor integrations for [VS Code](https://code.visualstudio.com/) and
[IntelliJ IDEA](https://www.jetbrains.com/idea/). Both launch `jah serve` for LSP features
and `jah debug` for DAP debugging. Install Rasta first using the latest-release
instructions in [README.md](../README.md#installation), then make sure `jah` is available
on `PATH` or configure its absolute path in the editor settings.

Every [GitHub Release](https://github.com/fralalonde/rasta/releases) attaches the editor
packages directly, and each platform archive carries the same packages:

- `rasta-vscode-<X.Y.Z>.vsix` — standard VS Code extension package.
- `rasta-intellij-<X.Y.Z>.zip` — IntelliJ IDEA plugin.

## VS Code extension

The `rasta-vscode/` extension speaks [LSP](https://microsoft.github.io/language-server-protocol/)
to `jah serve` and [DAP](https://microsoft.github.io/debug-adapter-protocol/) to `jah debug`.
It requires [VS Code](https://code.visualstudio.com/) 1.90 or newer and the
[KDL extension](https://marketplace.visualstudio.com/items?itemName=kdl-org.kdl)
`kdl-org.kdl` 2.1.3, declared as a VSIX dependency. It registers `Jahfile` and
`Jahfile.kdl` as [KDL](https://kdl.dev/), provides syntax and type diagnostics on open and
change, semantic-token coloring, completion, hover documentation, Ctrl-click definition,
and language configuration. It also adds a Run action for files with `fn main()`, launches
`jah serve`, and registers a debug adapter for `jah debug`.

### Install

Download `rasta-vscode-<X.Y.Z>.vsix` from the latest release and install it with the
standard VS Code command:

```sh
code --install-extension rasta-vscode-X.Y.Z.vsix
```

After extracting a platform archive, install the copy inside your Rasta version directory,
for example:

```sh
code --install-extension ~/.rsdk/tools/rasta/vX.Y.Z/rasta-vscode-X.Y.Z.vsix
```

The [VS Code Command Palette](https://code.visualstudio.com/docs/getstarted/userinterface#_command-palette)
also offers **Extensions: Install from VSIX...** for the downloaded package.

### Settings

If `jah` is outside `PATH`, point the extension at the installed binary:

```json
{
  "rasta.languageServer.command": "/absolute/path/to/jah",
  "rasta.languageServer.args": ["serve"],
  "rasta.run.command": "/absolute/path/to/jah",
  "rasta.debug.command": "/absolute/path/to/jah"
}
```

| Setting | Default | Purpose |
|---|---|---|
| `rasta.languageServer.command` | `jah` | Executable that starts the LSP server. |
| `rasta.languageServer.args` | `["serve"]` | Arguments passed to the LSP server. |
| `rasta.run.command` | `jah` | Executable used by the Run action. |
| `rasta.debug.command` | `jah` | Executable that starts the debug adapter. |

### Build and develop

From the repository root, package a local VSIX with the release version stamped in:

```sh
bin/rasta scripts/package_vsix.rasta vX.Y.Z dist
code --install-extension dist/rasta-vscode-X.Y.Z.vsix
```

The packaging script produces the standard VSIX layout directly and the extension uses its
own small JSON-RPC client. For development, open `rasta-vscode/` in VS Code and press F5
to launch an extension development host. More detail lives in
[rasta-vscode/README.md](../rasta-vscode/README.md).

## IntelliJ IDEA plugin

The `rasta-intellij/` plugin uses the platform LSP and DAP APIs. It provides `.rasta`
syntax highlighting, block and line comments, diagnostics, completion, hover, Ctrl-click
definition, semantic tokens, a Run Rasta File action and Run configuration for
`jah run`, and DAP debugging through `jah debug` with breakpoints across modules,
stepping, stack frames, scopes, locals including captured closure state, expression
evaluation, and panic/`Err` filters.

The release package targets IntelliJ IDEA Ultimate 2026.2 or newer (`since-build 262`),
where the platform DAP launch API is available, and requires the Ultimate module
(`com.intellij.modules.ultimate`). Building against an IntelliJ IDEA Ultimate 2024.3 SDK
produces the legacy variant (`since-build 243`).

### Install

Download `rasta-intellij-<X.Y.Z>.zip` from the latest release and use
**Settings | Plugins | Install Plugin from Disk...** to install it. Configure commands
and debug defaults under **Settings | Tools | Rasta**.

### Build locally

From the repository root:

```sh
bin/rasta scripts/build_intellij.rasta vX.Y.Z dist
```

Set `INTELLIJ_HOME` or `IDEA_HOME` to an IntelliJ installation when the SDK sits outside
standard local paths. The script compiles `rasta-intellij/src/main/java` against the IDE
libraries, packages `META-INF/plugin.xml` and classes into `rasta-intellij.jar`, and
produces the installable plugin zip. It selects the modern DAP launch provider when the
SDK has build 262 or newer and the legacy provider for 2024.3 SDKs. See
[rasta-intellij/README.md](../rasta-intellij/README.md) for the source layout.

## Debugging

Both editors start the same debug adapter:

```sh
jah debug [file.rasta | dir]
```

The adapter supports source breakpoints across the entry file and imported user modules,
`stopOnEntry`, `next`/`stepIn`/`stepOut`/`continue`/`pause`, stack traces, frame locals,
captured closure state, expression evaluation, and `panic`/`error`/`all` exception filters.
A VS Code launch configuration looks like:

```json
{
  "type": "rasta",
  "request": "launch",
  "name": "Debug Rasta File",
  "program": "${file}",
  "stopOnEntry": true,
  "stopOnPanic": true,
  "stopOnErr": false
}
```

The IntelliJ plugin exposes the same options under **Settings | Tools | Rasta** and in its
Run configuration. For the full protocol and runtime behavior, see
[debugger.md](debugger.md).
