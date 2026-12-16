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

From the repository root:

```sh
cd rasta-vscode
npx @vscode/vsce package
code --install-extension rasta-vscode-0.0.1.vsix
```

The extension has no npm dependencies; `vsce` packages the folder as-is.

## Settings

| Setting | Default | Purpose |
|---|---|---|
| `rasta.languageServer.command` | `jah` | Executable that starts the LSP server. |
| `rasta.languageServer.args` | `["serve"]` | Arguments passed to the command. |
