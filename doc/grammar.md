# Grammar

Bootstrap v0. Recursive descent, hand-rolled. EBNF-flavored, blunt.

```ebnf
program    = { stmt } EOF ;
block      = "{" { stmt } "}" ;

stmt       = useDecl
           | pubDecl
           | fnDecl
           | varDecl
           | "dread" "{" { spawn } "}"
           | enumDecl
           | structDecl
           | unionDecl
           | traitDecl
           | interfaceDecl
           | giveDecl
           | ident "=" expr
           | "while" expr block
           | "for" ident "in" expr block
           | expr
           ;

useDecl    = "use" useTarget ";" ;
useTarget  = modulePath "." ident
           | modulePath "." "{" ident { "," ident } [ "," ] "}" ;
modulePath = ident { "." ident } ;
pubDecl    = "pub" ( fnDecl | varDecl | enumDecl | structDecl | unionDecl
                   | traitDecl | interfaceDecl | giveDecl ) ;

fnDecl     = "fn" ident [ fnTypeParams ] "(" params ")" [ "->" type ] block ;
fnTypeParams = "<" fnTypeParam { "," fnTypeParam } ">" ;
fnTypeParam = ident [ ":" ident { "+" ident } ] ;
varDecl    = ("let" | "mut") ident [ ":" type ] "=" expr ;
spawn      = "spawn" block ;
params     = [ param { "," param } ] ;
param      = ident [ ":" type ] ;

enumDecl   = "enum" ident "{" ident { "," ident } [ "," ] "}" ;
structDecl = "struct" ident [ typeParams ] "{" field { "," field } [ "," ] "}" ;
unionDecl  = "union" ident [ typeParams ] "{" variant { "," variant } [ "," ] "}" ;
typeParams = "<" ident { "," ident } ">" ;
variant    = ident [ "(" type { "," type } ")" ] ;
field      = ident ":" type ;
traitDecl  = "trait" ident "{" { methodDecl } "}" ;
interfaceDecl = "interface" ident "{" { methodDecl } "}" ;
giveDecl   = "give" ident "for" typeAtom "{" { methodDecl } "}" ;
methodDecl = "fn" ident "(" params ")" [ "->" type ] ( block | ";" ) ;

expr       = or ;
or         = and { "||" and } ;
and        = bitOr { "&&" bitOr } ;
bitOr      = bitAnd { "|" bitAnd } ;
bitAnd     = equality { "&" equality } ;
equality   = comparison { ("==" | "!=") comparison } ;
comparison = additive { ("<" | "<=" | ">" | ">=") additive
                        | "is" type
                        | "in" additive } ;
additive   = multiplicative { ("+" | "-") multiplicative } ;
multiplicative = unary { ("*" | "/" | "%") unary } ;
unary      = "try" unary | "ref" unary | ("!" | "-") unary | postfix ;

postfix    = primary { call | field | "!" | "?" } ;
call       = "(" [ expr { "," expr } ] ")" ;
field      = "." (ident | int | floatIndex) ;

primary    = INT | FLOAT | STRING | "true" | "false" | "()"
           | "[" [ expr { "," expr } [ "," ] ] "]"
           | ident [ structLiteral ]
           | "(" expr ")"
           | "(" tupleItem { "," [ tupleItem ] } ")"
           | "if" expr block [ "else" ( block | ifExpr ) ]
           | "while" expr block
           | "break" | "continue"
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
           | "bitset" "of" ( typeAtom | INT ".." INT )
           | ident { "." ident } [ "<" type { "," type } ">" ] ;
```

## Notes

- `bitset of Tide` and `bitset of 0..63` name fixed-domain bitset types. Literals use
  `[a, b]`; `|`, `&`, `-`, `in`, and equality apply to matching bitset domains. Enum
  literals infer their enum domain; empty/range literals need an expected type. `bitset`
  and `of` are contextual type words, and `in` is contextual in expressions. See
  [language.md](language.md).
- `use module.path.item;` and `use module.path.{a, b};` import explicit public items from
  file-based modules; `std` resolves from bundled standard-library sources. `use` and
  `pub` are top-level declarations. Declarations are private by default; `pub` exposes a
  top-level declaration. Non-root modules allow declarations only, and import cycles,
  missing items, private items, and duplicate definitions report located errors. See
  [modules.md](modules.md).
- `let` immutable binding, `mut` movable. `ref expr` creates an explicit mutable cell of
  type `ref T`; cells use postfix `.get()` and `.set(value)`. The binding stays immutable
  unless declared `mut`, which controls rebinding to a different cell. Reference types are
  invariant; `ref (A | B)` is a reference to a union, while `ref A | B` is a union type.
  Cells are shared by handle through calls, closures, and dread snapshots; ordinary `mut`
  bindings keep snapshot semantics across dreads.
- Newlines are whitespace. Semicolons optional; expression parser stops where no operator fits.
- `if` chains: `else if` parses as nested `if` expression.
- `return` with no expression returns `()`.
- `while` and `for` loops evaluate to `()`. `break` exits the innermost loop and
  `continue` starts its next iteration; both are primary expressions with type `Never` and
  report `break outside loop` / `continue outside loop` when no enclosing loop exists in the
  current function, lambda, method, or `dread` spawn scope.
- `for name in iterable { body }` binds an immutable loop variable scoped to `body`. Tuples
  iterate their elements directly. Other iterables expose a trait or interface method
  `next(self) -> T | ()` taking zero extra parameters; `()` ends iteration and each other
  result is the loop element. `for` and `in` are contextual identifiers, while `break` and
  `continue` are keywords. See [language.md](language.md).
- `()` is the unit literal. `(a, b, ...)` is a tuple, trailing comma allowed, singleton `(a,)`.
  `(expr)` is grouping.
- `spawn` only inside `dread { }`. `dread` holds `spawn { }` blocks only.
- Lambda is `fn(params) { }` (no name). Named `fn` is statement-level.
- Enum: closed ordered variants; at least one; duplicate or enum-name variant rejected.
  Variants are immutable bindings in scope and reachable as `Enum.Variant`.
- Struct: nominal closed fields; at least one; duplicate rejected. Field types use the type
  syntax (`Int`, `Text`, `Int | Text`, `(Int, Text)`) and are checked statically.
  Struct literal recognized on `IDENT "{" IDENT ":"` lookahead, so `if cond {` still parses.
- Generic `struct` and `union` declarations accept optional `<T, U>` type parameters after
  the name: `union Option<T> { Some(T), None }`, `struct Box<T> { value: T }`,
  `union List<T> { Nil, Cons(T, List<T>) }`. Generic `enum` parameters are deferred until
  enum variants can carry payloads. Declared type names take matching type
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
- `trait Name { ... }` declares a static contract with required method signatures and
  optional default bodies; `interface Name { ... }` declares a dynamic contract whose
  methods are bodyless and whose name is a value type. `give Trait for Type { ... }`
  supplies method bodies for a non-generic named target type (`Int`, `Point`, `Tide`, ...).
  The `for` word is contextual. `give` checks duplicate implementations, missing/extra
  methods, package ambiguity rules, and signature matches. See [traits.md](traits.md).
- Named `fn` declarations accept optional type parameters with trait bounds:
  `fn render<T: Show + Measure>(x: T) -> Text { x.show() }`. Bounds are checked against
  declared traits, bodies treat type parameters as rigid, and calls check that concrete
  arguments implement all bounds. Trait and interface methods use postfix calls and take
  precedence over free-function postfix sugar after fields/variants/native methods.
  Interfaces coerce from implementing types at expected boundaries (`Display`, `Display | ()`)
  and dispatch dynamically; plain traits are contracts used through bounds.
- `try expr` propagates an `Err` alternative by early-returning it from the enclosing
  named `fn` or lambda; annotated returns must accept the propagated error union and
  unannotated returns infer it. `try` outside a function or on a type without `Err` is a
  static error. Postfix `!` unwraps a union result; `Err(...)` becomes a panic. Postfix `?`
  catches a foreign call's RuntimeException as `Err` (checked exceptions already arrive as
  `Err`).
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
- Reserved tokens: `is` outside expressions → syntax error with doc hint. `ref`, `trait`,
  `interface`, and `give` are live keywords.
- Foreign-call `?` suffix and `!` unwrap are live; see [errors.md](errors.md).

## Lexical

- Ident: `[A-Za-z_][A-Za-z0-9_]*`.
- Int: digits → `Long`. Float: digits `.` digits → `Double`.
- Text: `"..."`, escapes `\n \t \r \" \\`; no newline inside.
- Comments: `//` to EOL, `/* ... */`.
- Operators: `+ - * / % == != < <= > >= && || & | ! = ( ) { } [ ] , ; : .`
  `->` for function types/returns (single `&`/`|` are type/grammar tokens; expressions do
  not consume them).
- Keywords: `fn let mut if else while break continue use pub true false dread spawn return enum struct union match is try trait interface give ref`. `for`, `in`, `bitset`, and `of` are contextual identifiers.

Design-only grammar lives in [types.md](types.md), [unions.md](unions.md),
[enums.md](enums.md), [traits.md](traits.md), [errors.md](errors.md).
