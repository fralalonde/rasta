# LSP

`jah serve` starts the Rasta language server on stdio. Module: `rasta-lsp`.
Point any LSP client at `jah serve` with `.rasta` files. Zero execution, zero config files.

## Capabilities

| LSP method | What |
|---|---|
| `initialize` | sync kind 1 (full), completion, hover, semantic tokens |
| `textDocument/didOpen` / `didChange` / `didClose` | store text; publish diagnostics |
| `textDocument/publishDiagnostics` | parse errors with `file:line:col` reason; empty clears |
| `textDocument/semanticTokens/full` | syntax coloring tokens |
| `textDocument/completion` | live keywords, builtins, identifiers in document; filters by prefix |
| `textDocument/hover` | markdown help for keywords, builtins, types |
| `shutdown` / `exit` | clean stop |

## Semantic token types

`keyword`, `function`, `variable`, `type`, `string`, `number`, `comment`, `operator`, `boolean`.

Comments (`//`, `/* */`), strings, numbers, keywords, declared names (`wuk`, `struct`,
`enum`), builtins, uppercase type names, operators. No modifiers.

## Completion

Keywords: `wuk fix vary if else true false nada clot catch bleed dread spawn return enum struct`.
Builtins: `print len ord succ pred`. Plus identifiers already in the buffer.
Kind: keyword 14, builtin 3, identifier 6. Prefix under cursor filters; trigger char `.`.

## Hover

Returns markdown for live keywords and builtins (`wuk`, `fix`, `vary`, `if`, `clot`,
`bleed`, `dread`, `spawn`, `return`, `enum`, `struct`, `print`, `len`, `ord`, `succ`,
`pred`, etc.) with the word range. Unknown words → null.

## Architecture

- `rasta.lsp.LspTransport` — Content-Length JSON-RPC framing, UTF-8, `serializeNulls`.
- `RastaLspServer` — message loop, document map, handlers. `stdio` only.
- `RastaDiagnostics` — runs `Lexer` + `Parser`, converts `RastaSyntaxException`
  line/column/reason to an LSP diagnostic (severity 1, source `rasta`).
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
