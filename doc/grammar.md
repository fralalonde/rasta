# Grammar

Bootstrap v0. Recursive descent, hand-rolled. EBNF-flavored, blunt.

```ebnf
program    = { stmt } EOF ;
block      = "{" { stmt } "}" ;

stmt       = wukDecl
           | varDecl
           | "dread" "{" { spawn } "}"
           | enumDecl
           | structDecl
           | ident "=" expr
           | expr
           ;

wukDecl    = "wuk" ident "(" params ")" block ;
varDecl    = ("fix" | "vary") ident "=" expr ;
spawn      = "spawn" block ;
params     = [ ident { "," ident } ] ;

enumDecl   = "enum" ident "{" ident { "," ident } [ "," ] "}" ;
structDecl = "struct" ident "{" field { "," field } [ "," ] "}" ;
field      = ident ":" typeTokens ;

expr       = or ;
or         = and { "||" and } ;
and        = equality { "&&" equality } ;
equality   = comparison { ("==" | "!=") comparison } ;
comparison = additive { ("<" | "<=" | ">" | ">=") additive } ;
additive   = multiplicative { ("+" | "-") multiplicative } ;
multiplicative = unary { ("*" | "/" | "%") unary } ;
unary      = ("!" | "-") unary | postfix ;

postfix    = primary { call | field } ;
call       = "(" [ expr { "," expr } ] ")" ;
field      = "." (ident | int | floatIndex) ;

primary    = INT | FLOAT | STRING | "true" | "false" | "nada"
           | ident [ structLiteral ]
           | "(" expr ")"
           | "(" tupleItem { "," [ tupleItem ] } ")"
           | "if" expr block [ "else" ( block | ifExpr ) ]
           | "wuk" "(" params ")" block
           | "clot" block "catch" ident block
           | "bleed" expr
           | "return" [ expr ]
           ;

structLiteral = "{" ident ":" expr { "," ident ":" expr } [ "," ] "}" ;
tupleItem     = expr ;
```

## Notes

- `fix` fixed binding, `vary` movable.
- Newlines are whitespace. Semicolons optional; expression parser stops where no operator fits.
- `if` chains: `else if` parses as nested `if` expression.
- `return` with no expression returns `nada`.
- `spawn` only inside `dread { }`. `dread` holds `spawn { }` blocks only.
- Lambda is `wuk(params) { }` (no name). Named `wuk` is statement-level.
- Enum: closed ordered variants; at least one; duplicate or enum-name variant rejected.
  Variants are fixed bindings in scope and reachable as `Enum.Variant`.
- Struct: nominal closed fields; at least one; duplicate rejected. Field types are token
  runs for now (`Int`, `Text`, `Int | Text`, `(Int, Text)`); checked by the type checker later.
  Struct literal recognized on `IDENT "{" IDENT ":"` lookahead, so `if cond {` still parses.
- Tuple: `(a, b, ...)`, trailing comma allowed, singleton `(a,)`. `(expr)` is grouping.
  `()` rejected: use `nada`.
- Tuple index chains like `pair.0.1` parse via float-token split (`0.1` after dot → `.0` then `.1`).
- Reserved tokens: `valahala`, `ref`, `trait`, `interface`, `give`, `is` → syntax error with doc hint.

## Lexical

- Ident: `[A-Za-z_][A-Za-z0-9_]*`.
- Int: digits → `Long`. Float: digits `.` digits → `Double`.
- Text: `"..."`, escapes `\n \t \r \" \\`; no newline inside.
- Comments: `//` to EOL, `/* ... */`.
- Operators: `+ - * / % == != < <= > >= && || & | ! = ( ) { } , ; : .`
  (single `&`/`|` are type/grammar tokens; expressions do not consume them).
- Keywords: `wuk fix vary if else true false nada clot catch bleed dread spawn return enum struct`.

Design-only grammar lives in [types.md](types.md), [unions.md](unions.md),
[enums.md](enums.md), [traits.md](traits.md), [valahala.md](valahala.md).
