# Grammar

Bootstrap v0. Recursive descent, hand-rolled. EBNF-flavored, blunt.

```ebnf
program    = { stmt } EOF ;
block      = "{" { stmt } "}" ;

stmt       = fnDecl
           | varDecl
           | "dread" "{" { spawn } "}"
           | enumDecl
           | structDecl
           | unionDecl
           | ident "=" expr
           | "while" expr block
           | expr
           ;

fnDecl     = "fn" ident "(" params ")" [ "->" type ] block ;
varDecl    = ("let" | "mut") ident [ ":" type ] "=" expr ;
spawn      = "spawn" block ;
params     = [ param { "," param } ] ;
param      = ident [ ":" type ] ;

enumDecl   = "enum" ident [ typeParams ] "{" ident { "," ident } [ "," ] "}" ;
structDecl = "struct" ident [ typeParams ] "{" field { "," field } [ "," ] "}" ;
unionDecl  = "union" ident [ typeParams ] "{" variant { "," variant } [ "," ] "}" ;
typeParams = "<" ident { "," ident } ">" ;
variant    = ident [ "(" type { "," type } ")" ] ;
field      = ident ":" type ;

expr       = or ;
or         = and { "||" and } ;
and        = equality { "&&" equality } ;
equality   = comparison { ("==" | "!=") comparison } ;
comparison = additive { ("<" | "<=" | ">" | ">=") additive | "is" type } ;
additive   = multiplicative { ("+" | "-") multiplicative } ;
multiplicative = unary { ("*" | "/" | "%") unary } ;
unary      = ("!" | "-") unary | postfix ;

postfix    = primary { call | field | "!" | "?" } ;
call       = "(" [ expr { "," expr } ] ")" ;
field      = "." (ident | int | floatIndex) ;

primary    = INT | FLOAT | STRING | "true" | "false" | "()"
           | ident [ structLiteral ]
           | "(" expr ")"
           | "(" tupleItem { "," [ tupleItem ] } ")"
           | "if" expr block [ "else" ( block | ifExpr ) ]
           | "while" expr block
           | "fn" "(" params ")" [ "->" type ] block
           | "match" expr "{" pattern [ "if" expr ] "=>" expr { "," pattern [ "if" expr ] "=>" expr } [ "," ] "}"
           | "return" [ expr ]
           ;

pattern    = "_" | ident | literal
           | "(" ")" | "(" pattern [ "," pattern { "," pattern } [ "," ] ] ")"
           | path [ "(" [ pattern { "," pattern } ] ")" ]
           | ident "{" [ fieldPat { "," fieldPat } [ "," ] ] "}"
           ;
fieldPat   = ident [ ":" pattern ] ;
path       = ident { "." ident } ;

structLiteral = "{" ident ":" expr { "," ident ":" expr } [ "," ] "}" ;
tupleItem     = expr ;
```

```ebnf
type       = unionType [ "->" type ] ;
unionType  = typeAtom { "|" typeAtom } ;
typeAtom   = "(" ")" | "(" type { "," type } [ "," ] ")" | "ref" typeAtom
           | ident { "." ident } [ "<" type { "," type } ">" ] ;
```

## Notes

- `let` immutable binding, `mut` movable.
- Newlines are whitespace. Semicolons optional; expression parser stops where no operator fits.
- `if` chains: `else if` parses as nested `if` expression.
- `return` with no expression returns `()`.
- `()` is the unit literal. `(a, b, ...)` is a tuple, trailing comma allowed, singleton `(a,)`.
  `(expr)` is grouping.
- `spawn` only inside `dread { }`. `dread` holds `spawn { }` blocks only.
- Lambda is `fn(params) { }` (no name). Named `fn` is statement-level.
- Enum: closed ordered variants; at least one; duplicate or enum-name variant rejected.
  Variants are immutable bindings in scope and reachable as `Enum.Variant`. Enums may
  declare type parameters; each variant value instantiates them.
- Struct: nominal closed fields; at least one; duplicate rejected. Field types use the type
  syntax (`Int`, `Text`, `Int | Text`, `(Int, Text)`) and are checked statically.
  Struct literal recognized on `IDENT "{" IDENT ":"` lookahead, so `if cond {` still parses.
- Generic declarations accept optional `<T, U>` type parameters after the name:
  `union Option<T> { Some(T), None }`, `struct Box<T> { value: T }`,
  `union List<T> { Nil, Cons(T, List<T>) }`. Declared type names take matching type
  arguments in annotations (`Option<Int>`, `Box<Box<Int>>`); zero or extra arguments are
  errors. Type parameters cannot repeat, use builtin type names, or equal the type name.
  Field and payload templates resolve type parameters in declaration scope; recursive
  references spell out their arguments (`List<T>`). Runtime type tags erase type arguments.
- Tuple index chains like `pair.0.1` parse via float-token split (`0.1` after dot → `.0` then `.1`).
- `union` declares a nominal tagged union. Unit variants are values (`Shape.Point`);
  payload variants are constructor functions (`Shape.Circle(1.5)`). The companion tag enum
  is `Shape.Tag`; `discriminant(shape)` returns a value of that enum. Constructors, struct
  literals, field access, and pattern bindings instantiate generic declarations and infer
  type arguments from concrete arguments, fields, annotations, and match subjects.
- Postfix `!` unwraps a union result; `Err(...)` becomes a panic. Postfix `?` catches a
  foreign call's RuntimeException as `Err` (checked exceptions already arrive as `Err`).
- `match` expressions try arms top to bottom with optional `if` guards. Pattern details in
  [patterns.md](patterns.md). Uppercase identifiers are constant/path patterns; lowercase
  identifiers bind.
- `panic`, `Err`, `discriminant`, `reflect`, `channel`, `atomic`, and `javaClass` are builtin
  functions. Plain
  `receiver.fn(args)` is method-call sugar for `fn(receiver, args)` (fields win).
- Annotations: `let`/`mut` bindings, function/lambda parameters and return types, struct
  fields, union payloads, and function value types (`Int -> Text`). The checker validates
  them against inference and reports located expected/got errors.
- `expr is Type` is a `Bool` runtime tag test and static narrowing guard. Types include
  primitives, `()`, `Err<E>`, tuples, named enums/structs/unions, anonymous unions,
  `Shape.Tag`, `Fn`, and function types.
- Reserved tokens: `ref` at statement start, `trait`, `interface`, `give` → syntax error
  with doc hint.
- Foreign-call `?` suffix and `!` unwrap are live; see [errors.md](errors.md).

## Lexical

- Ident: `[A-Za-z_][A-Za-z0-9_]*`.
- Int: digits → `Long`. Float: digits `.` digits → `Double`.
- Text: `"..."`, escapes `\n \t \r \" \\`; no newline inside.
- Comments: `//` to EOL, `/* ... */`.
- Operators: `+ - * / % == != < <= > >= && || & | ! = ( ) { } , ; : .`
  `->` for function types/returns (single `&`/`|` are type/grammar tokens; expressions do
  not consume them).
- Keywords: `fn let mut if else while true false dread spawn return enum struct union match is`.

Design-only grammar lives in [types.md](types.md), [unions.md](unions.md),
[enums.md](enums.md), [traits.md](traits.md), [errors.md](errors.md).
