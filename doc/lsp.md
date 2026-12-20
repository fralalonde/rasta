# LSP

`jah serve` starts the Rasta language server on stdio. Module: `rasta-lsp`.
Point any LSP client at `jah serve` with `.rasta` files. Zero execution, zero config files.

## Capabilities

| LSP method | What |
|---|---|
| `initialize` | sync kind 1 (full), completion, hover, definition, semantic tokens |
| `textDocument/didOpen` / `didChange` / `didClose` | store text; publish diagnostics |
| `textDocument/publishDiagnostics` | module-graph syntax/type diagnostics with `file:line:col` reason; empty clears |
| `textDocument/semanticTokens/full` | syntax coloring tokens |
| `textDocument/completion` | live keywords, builtins, identifiers in document; filters by prefix |
| `textDocument/hover` | markdown help for keywords, builtins, types |
| `textDocument/definition` | Ctrl-click go to definition for functions, types, locals, params, enum variants, and imported symbols |
| `shutdown` / `exit` | clean stop |

## Semantic token types

`keyword`, `function`, `variable`, `type`, `string`, `number`, `comment`, `operator`, `boolean`.

Comments (`//`, `/* */`), strings, numbers, keywords, declared names (`fn`, `struct`,
`enum`), builtins, uppercase type names, operators. No modifiers.

## Completion

Keywords: `fn let mut if else while break continue use pub true false dread spawn return enum struct union match`.
Builtins: `print len ord succ pred panic Err discriminant reflect channel atomic javaClass rustLibrary`. Plus identifiers already in the buffer.
Kind: keyword 14, builtin 3, identifier 6. Prefix under cursor filters; trigger char `.`.

## Hover

Returns markdown for live keywords and builtins (`fn`, `let`, `mut`, `if`, `while`, `dread`,
`spawn`, `return`, `enum`, `struct`, `union`, `match`, `discriminant`, `reflect`, `channel`,
`atomic`, `javaClass`, `rustLibrary`, `print`, `len`, `ord`, `succ`, `pred`, `panic`, `Err`, etc.) with the word
range. Unknown words → null.

## Architecture

- `rasta.lsp.LspTransport` — Content-Length JSON-RPC framing, UTF-8, `serializeNulls`.
- `RastaLspServer` — message loop, document map, handlers. `stdio` only.
- `RastaDiagnostics` — validates the module graph via `RastaModules.checkSource`, converts
  `RastaSyntaxException` line/column/reason to an LSP diagnostic (severity 1, source `rasta`).
- `RastaDefinitions` — resolves `textDocument/definition` by tokenizing the source,
  loading the module graph, matching local declarations/params/loop bindings and
  `use` imports, and searching imported modules for public symbols, enum variants, and
  fields. Returns a file URI and name-token range for VS Code Ctrl-click navigation.
- `RastaSemanticTokens` — stateless scanner for comments/strings/numbers/idents/operators.
- `RastaLspFeatures` — completion items and hover table.
- `jah serve` delegates to `RastaLspServer.run(System.in, System.out, err)`; no logs on stdout.

## Editor setup

Example generic stdio client config:

```json
{
  "command": "jah",
  "args": ["serve"],
  "filetypes": ["rasta"],
  "rootMarkers": ["Jahfile", ".mvn"]
}
```

Use an absolute path to `bin/jah` if not on `PATH`. Server works with full-text sync;
clients should advertise `textDocumentSync: 1`. Diagnostics update on open and change.

## Tests

`rasta-lsp/src/test/java/rasta/lsp/RastaLspServerTest.java` drives the server over
framed stdio: initialize capabilities, open/change diagnostics, completion, hover,
semantic tokens, prefix filtering, unknown method error.

## VS Code extension

The `rasta-vscode/` module packages a VS Code extension with a small JSON-RPC LSP
client. Release GitHub Releases attach `rasta-vscode-<X.Y.Z>.vsix` built by
`scripts/package_vsix.py`, and every platform archive carries the same VSIX package. The
extension declares `kdl-org.kdl` version `2.1.3` as its KDL dependency, registers
`Jahfile` and `Jahfile.kdl` as KDL, spawns `jah serve`, forwards document sync,
publishes diagnostics, registers completion, hover, semantic-tokens, and a Run CodeLens
plus editor title action for Rasta files containing `fn main()`. Package and install:

```sh
code --install-extension rasta-vscode-X.Y.Z.vsix
```

Build a local package from the repository root with:

```sh
python3 scripts/package_vsix.py vX.Y.Z dist
code --install-extension dist/rasta-vscode-X.Y.Z.vsix
```

The extension also contributes a Rasta debug adapter descriptor that starts `jah debug`
and launch attributes for `program`, `stopOnEntry`, `stopOnPanic`, and `stopOnErr`. The
IntelliJ plugin in `rasta-intellij/` consumes the same `jah serve` and `jah debug`
protocols through IntelliJ's platform LSP and DAP APIs; both editors offer completion,
hover, Ctrl-click definition, semantic tokens, diagnostics, Run, and DAP breakpoints with
stepping, locals, closure state, expression evaluation, and panic/`Err` stops.
