# Grammar

Bootstrap v0. Recursive descent, hand-rolled. EBNF-flavored, blunt.

```ebnf
program    = { stmt } EOF ;
block      = "{" { stmt } "}" ;

stmt       = wukDecl
           | varDecl
           | "dread" "{" { spawn } "}"
           | ident "=" expr
           | expr
           ;

wukDecl    = "wuk" ident "(" params ")" block ;
varDecl    = ("fi" | "vary") ident "=" expr ;
spawn      = "spawn" block ;
params     = [ ident { "," ident } ] ;

expr       = or ;
or         = and { "||" and } ;
and        = equality { "&&" equality } ;
equality   = comparison { ("==" | "!=") comparison } ;
comparison = additive { ("<" | "<=" | ">" | ">=") additive } ;
additive   = multiplicative { ("+" | "-") multiplicative } ;
multiplicative = unary { ("*" | "/" | "%") unary } ;
unary      = ("!" | "-") unary | postfix ;

postfix    = primary { "(" [ expr { "," expr } ] ")" | "." ident } ;

primary    = INT | FLOAT | STRING | "true" | "false" | "nada"
           | ident
           | "(" expr ")"
           | "if" expr block [ "else" ( block | ifExpr ) ]
           | "wuk" "(" params ")" block
           | "clot" block "catch" ident block
           | "bleed" expr
           | "return" [ expr ]
           ;
```

## Notes

- Newlines are whitespace. Semicolons optional; expression parser stops where no operator fits.
- `if` chains: `else if` parses as nested `if` expression.
- `return` with no expression returns `nada`.
- `spawn` only inside `dread { }`. `dread` holds `spawn { }` blocks only.
- Lambda is `wuk(params) { }` (no name). Named `wuk` is statement-level.
- Function/lambda bodies are blocks; last expression is value.
- Reserved tokens: `valahala`, `selecta`, `marley`, `ref` → syntax error with doc hint.

## Lexical

- Ident: `[A-Za-z_][A-Za-z0-9_]*`.
- Int: digits → `Long`. Float: digits `.` digits → `Double`.
- Text: `"..."`, escapes `\n \t \r \" \\`; no newline inside.
- Comments: `//` to EOL, `/* ... */`.
- Operators: `+ - * / % == != < <= > >= && || ! = ( ) { } , ; : .`
- Single `&` or `|` is an error; say `&&`/`||`.

Planned: `selecta` pattern arms, `valahala` declarations, `ref` types, annotations.
