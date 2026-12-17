# Rasta for VS Code

VS Code language support for Rasta. The extension launches the Rasta language
server with `jah serve` and speaks LSP over stdio.

Features:

- Parse diagnostics on open and change, with `file:line:col` messages.
- Semantic tokens for syntax coloring: keywords, functions, variables, types,
  strings, numbers, comments, operators, and booleans.
- Completion for live keywords, builtins, and identifiers in the document.
- Hover documentation for keywords and builtins.
- TextMate grammar and language configuration as a lightweight fallback.

## Requirements

- VS Code 1.90 or newer.
- `jah` available on `PATH`, or set `rasta.languageServer.command` to the
  absolute path of `bin/jah` from the Rasta checkout.
- The Rasta repository built once with Maven so `jah/target/jah.jar` exists:

```sh
mvn -q package
```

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
python3 scripts/package_vsix.py vX.Y.Z dist
code --install-extension dist/rasta-vscode-X.Y.Z.vsix
```

The extension has no npm dependencies; the packaging script produces the standard VSIX
layout directly.

## Settings

| Setting | Default | Purpose |
|---|---|---|
| `rasta.languageServer.command` | `jah` | Executable that starts the LSP server. |
| `rasta.languageServer.args` | `["serve"]` | Arguments passed to the command. |
