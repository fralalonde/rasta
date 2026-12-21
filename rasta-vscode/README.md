# Rasta for VS Code

VS Code language support for Rasta. The extension launches the Rasta language
server with `jah serve` and speaks LSP over stdio.

Features:

- KDL integration: requires the `kdl-org.kdl` extension at version `2.1.3` and
  registers `Jahfile` and `Jahfile.kdl` as KDL.
- Suggested Run action: a `▶ Run Rasta File` CodeLens on `fn main()` and an
  editor title Run button for Rasta files with a `fn main()` method. The action
  saves the file and runs `jah run <file>` in an integrated terminal.
- Syntax and type diagnostics on open and change, with `file:line:col` messages.
- Semantic tokens for syntax coloring: keywords, functions, variables, types,
  strings, numbers, comments, operators, and booleans.
- Completion for live keywords, builtins, and identifiers in the document.
- Hover documentation for keywords and builtins.
- Ctrl-click go to definition for locals, parameters, types, enum variants, and
  symbols imported from user modules.
- Debugging through `jah debug`: launch configurations, breakpoints across modules,
  step in/over/out, locals and captured closure values, expression evaluation, and
  panic/`Err` stop filters.
- TextMate grammar and language configuration as a lightweight fallback.

## Requirements

- VS Code 1.90 or newer.
- KDL extension `kdl-org.kdl` version `2.1.3` (declared as a VSIX dependency;
  VS Code installs it with the Rasta extension).
- Rasta installed from the latest release, with `jah` available on `PATH`, or the
  `rasta.languageServer.command`, `rasta.run.command`, and `rasta.debug.command`
  settings pointed at the installed `jah` executable.

For a source checkout, build once with `mvn -q package` so `jah/target/jah.jar` exists
and use the checkout's `bin/jah` in the command settings. Complete setup and debugging
documentation lives in [doc/editors.md](../doc/editors.md).

## Run from source

1. Open the `rasta-vscode` folder in VS Code.
2. Press F5 to launch an Extension Development Host.
3. Open a `.rasta` file or a folder containing a `Jahfile`.

The development host uses your normal settings. If `jah` is outside `PATH`, add
this to your settings:

```json
{
  "rasta.languageServer.command": "/absolute/path/to/rasta/bin/jah",
  "rasta.languageServer.args": ["serve"]
}
```

## Package and install

Release archives and GitHub Releases attach a ready `rasta-vscode-<X.Y.Z>.vsix`
package. Install it with the standard VS Code command:

```sh
code --install-extension rasta-vscode-X.Y.Z.vsix
```

The VS Code Command Palette also offers Extensions: Install from VSIX... for the
downloaded package.

From the repository root, build a local package with the release version stamped in:

```sh
bin/rasta scripts/package_vsix.rasta vX.Y.Z dist
code --install-extension dist/rasta-vscode-X.Y.Z.vsix
```

The extension has no npm dependencies; the packaging script produces the standard VSIX
layout directly.

## Debugging

Press F5 with a `.rasta` file active, or use **Run and Debug** and choose **Rasta
Debugger**. The default launch configuration uses `${file}` and sets `stopOnEntry` and
`stopOnPanic`; `stopOnErr` is available for pausing when an `Err(...)` value is created.
Breakpoints work across imported modules, and the debug sidebar shows stack frames,
locals, captured closure values, and expression evaluation.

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

## Settings

| Setting | Default | Purpose |
|---|---|---|
| `rasta.languageServer.command` | `jah` | Executable that starts the LSP server. |
| `rasta.languageServer.args` | `["serve"]` | Arguments passed to the command. |
| `rasta.run.command` | `jah` | Executable used by the Run action. |
| `rasta.debug.command` | `jah` | Executable that starts the DAP debug adapter (`jah debug`). |

## License

Rasta is distributed under the GNU General Public License v3.0 or later. See the
repository's [LICENSE](../LICENSE).
