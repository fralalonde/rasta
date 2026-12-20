# Glossary

Blunt dictionary.

| Term | Means |
|---|---|
| Rasta | The language. Truffle engine. |
| Irie | Good. `rastac check` success says `irie`. |
| Jah | Honor and respect. Build tool is lowercase `jah`. |
| `jah` | Built-in build tool. Maven 4 inside, KDL outside. |
| `dread` / dreads | Structured concurrency scope/tasks on virtual threads. |
| `spawn` | One child task inside `dread`. Joins before dread exits. |
| `panic` | Unwind to the thread/dread default handler. `panic("reason")`. Defects and unchecked host throwables. |
| `Err` | `Err<E>` error wrapper value in a union. Expected/recoverable failures. Constructor `Err(value)`, payload `.value`. |
| `let` | Immutable binding. |
| `mut` | Movable binding. |
| `fn` | Function. Named `fn`, lambda `fn(x) { }`. |
| `()` | Unit value and unit type. Quiet block / missing else / empty return. |
| `enum` | Closed, ordered, first-class scalar enum type and variants. |
| `union` | Nominal closed tagged union with unit or payload variants. Companion tag enum `Name.Tag`. Sealed-interface lowering. |
| `struct` | Nominal closed product type with named fields. No inheritance. |
| `discriminant` | Builtin bridge: union value → active variant as companion tag enum. Also postfix `value.discriminant()`. |
| `match` | Pattern matching expression with arms, guards, bindings, destructuring. See doc/patterns.md. |
| Pattern | `_`, binding, literal, enum/union variant, `Err(p)`, tuple, struct shape. |
| `reflect` | Runtime reflection: `value.reflect()` returns metadata record with kind/name/fields/variants/arity. |
| `javaClass` | Java FFI class handle: `.new`, static members, instances with postfix methods. |
| Postfix method | `receiver.fn(args)` sugar for `fn(receiver, args)`; fields take priority. |
| `!` | Postfix unwrap: removes `Err` alternatives from a union type; an `Err` runtime value (including an Exception) becomes a panic. |
| `?` | Postfix foreign-call suffix catching Java RuntimeExceptions as `Err` values. |
| `try` | Prefix propagation: unwraps a success value from an error union or returns the `Err` from the enclosing function. |
| Tuple | `(a, b, c)`. Positional product value; `.0`, `.1`. |
| Union | Anonymous inline sum type. Design; docs/unions.md. |
| `trait` | Static contract with method signatures/defaults and generic bounds. Live; docs/traits.md. |
| `give` | Implementation block: `give Trait for Type { ... }`. Live for non-generic named targets. |
| `interface` | Dynamic dispatch value contract, no inheritance. Live; docs/traits.md. |
| `ref` | Explicit mutable reference cell: `ref expr`, type `ref T`, methods `.get()`/`.set(v)`. Live; invariant and identity-compared. |
| `?` | Foreign-call suffix adding `Err<RuntimeException>` to the call's error union. Design; docs/errors.md. |
| KDL | Manifest syntax for `Jahfile`. Not XML. |
| `rasta` | Primary interpreter command: `rasta file.rasta`, `rasta run`, `rasta check`, `rasta test`, `rasta eval`. |
| `rastac` | Compiler front-end CLI. Check/run now, bytecode backend later. |
| `rasta-lsp` | Language server module. `jah serve`. |
| `rasta-vscode` | VS Code extension module. Launches `jah serve` over LSP. |
| `rasta-lang` | Truffle language library module. |
| LSP | Language Server Protocol. Diagnostics, coloring, completion, hover. |
| One love | Ship it, present values, all dreads join. |
