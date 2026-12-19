# Types

Blunt overview. No inheritance anywhere. Closed world, clear rules.

## Built-in types

| Type | Values | Notes |
|---|---|---|
| `Int` | `42`, `-7` | 64-bit signed |
| `Float` | `3.14` | 64-bit; `Int` promotes in mixed math |
| `Bool` | `true`, `false` | strict; truth follows `Bool` values |
| `Text` | `"one love"` | UTF-16 text; `.length` |
| `()` | `()` | unit type, empty value |
| `Err<E>` | `Err(value)` | error payload wrapper, `.value` |
| `Fn` | `fn(x) { x }` | function value |

`()` is the unit value and unit type. Quiet blocks, missing `else` branches, and `return;`
produce `()`. Every value is present. Expected failures use `Err<E>` inside a union.
Defects call `panic(msg)` and unwind to the thread/dread default handler. See
[errors.md](errors.md).

## Composite types

- **Tuples**: `(T1, T2, ...)`; values `(a, b, ...)`; access `.0`, `.1`; size with `len`.
- **Structs**: nominal, closed fields. Declared with `struct Name { field: Type, ... }`.
  Construct with `Name { field: value, ... }`. Field access `.field`. Field updates replace
  the binding. No methods, no inheritance. Behavior comes from traits/interfaces.
- **Enums**: nominal, closed, ordered scalar variants. Values are first-class. See [enums.md](enums.md).
- **Declared unions**: nominal closed tagged sums with payload variants, declared by `union Name { ... }`. Each union has a companion ordered tag enum `Name.Tag`. See [unions.md](unions.md).
- **Generic declarations**: `struct` and `union` accept type parameters after the name,
  e.g. `union Option<T> { Some(T), None }`, `struct Box<T> { value: T }`, and
  `union List<T> { Nil, Cons(T, List<T>) }`. Annotations pass type arguments
  (`Option<Int>`, `Box<(Int, Text)>`), checked for exact arity. Constructors, struct
  literals, field access, and patterns instantiate parameters and infer arguments from
  surrounding expressions and annotations. Parameters are rigid placeholders in templates
  and erase at runtime; recursive declaration references write their arguments.
- **Anonymous unions**: inline structural sums `A | B | C` with `is` narrowing. See [unions.md](unions.md).
- **Values and references**: values are inline by default. An explicit reference cell
  has type `ref T`: `ref expr` creates a cell holding a copy of `expr`; `cell.get()`
  reads the current value and `cell.set(value)` replaces it. Cells are invariant
  (`ref Int` is distinct from `ref Int | Text`), compare by identity with `==`, and are
  shared by handle across function calls, closures, struct/union/tuple fields, and dread
  snapshots. A `let cell = ref 0` binding cannot be rebound, while its cell contents stay
  mutable through `.set`; `mut cell` also allows rebinding to a different cell. `mut`
  bindings keep their snapshot semantics across dreads; reference cells are the explicit
  shared-mutable building block. `ref (T | U)` writes a reference to a union; `ref T | U`
  is a union of a reference and another member.
- **Functions**: `T1 -> T2 -> ... -> R`; arity checked at call sites. Generic functions use
  explicit type parameters and trait bounds (`fn render<T: Show + Measure>(x: T)`).

## No inheritance

There is no `extends`, no subclass, no open class, no virtual-by-default hierarchy.

- Structs and enums are final.
- Enums have variants, not subtypes. A `Tide` is distinct from `Int`; `ord` converts explicitly.
- Traits compose with `+` bounds and belong to no inheritance tree.
- Interfaces are standalone contracts with no hierarchy. Interface values coerce from
  implementing types at expected boundaries and dispatch dynamically.
- `give Trait for Type { ... }` supplies trait/interface implementations for non-generic
  named types, with method-signature and completeness checks.
- Polymorphism takes three clean forms:
  1. **Trait bound** — statically checked generic contract, specialized in the future
     bytecode backend; bootstrap dispatch uses a type/method table. See [traits.md](traits.md).
  2. **Union type** — a closed set of member types, narrowed with `is`. See [unions.md](unions.md).
  3. **Interface** — dynamic dispatch value type for one contract, coerced at expected
     boundaries. See [traits.md](traits.md).

Composition handles reuse. Fields hold data; functions hold contracts.

## Equality and order

- `==`/`!=`: value equality for tuples, structs, enums, numbers (Int/Float promote), Text, Bool, `()`.
  Functions have identity equality. Mixing enum types or enum with non-enum is a panic/static error.
- `< <= > >=`: Int, Float, Text (lexicographic), and same-type enums (ordinal order).
  Other types are panic/static error.
- Structs/tuples compare structurally. Every field takes part.

## Inference

Full Hindley-Milner for the core. Unions join branches and annotations; traits bound
generics and interfaces coerce at expected boundaries; enums/tuples/structs are
nominal/structural types. See [inference.md](inference.md).

Annotations stay optional for ordinary fns. Annotate at boundaries where a union or
interface is the point. Annotations are checked against inference.

## Builtin schemes

```text
print : forall a. a -> ()
len   : Text -> Int  |  (a, b, ...) -> Int  // overload resolved statically
ord   : Enum -> Int
succ  : E -> E        // E same enum type; panic/static error at last
pred  : E -> E        // E same enum type; panic/static error at first
panic : Text -> Never // unwinds to thread/dread default handler
Err   : a -> Err<a>   // error payload constructor
discriminant : forall U:Union. U -> U.Tag   // active variant as companion tag enum
+     : Int|Float math rules; Text + a -> Text
== != : same type -> Bool (numeric Int/Float promotion allowed)
```

## Status

Runtime in bootstrap v0: all values above exist and behave as described, including unit
`()`, `Err(value)` with `.value`, `!` unwrap, declared `union` values, companion tag enums
via `discriminant`, generic declaration templates erased at runtime, and panic handling.
The static HM checker runs before execution and covers inference, let-polymorphism,
optional annotations, unions with joins and `is` narrowing, patterns, generic declaration
instantiation and arity checks, trait/interface declarations, generic type parameters with
multi-trait bounds, interface coercions, numeric promotion, and helpful located
diagnostics. Known literal Java FFI handles reflect to Java class/object types with
checked-exception error unions; unknown or dynamic FFI values stay `Dynamic`. `try`/`?`/`!`
and exhaustive `Err` flow follow [errors.md](errors.md). Explicit `ref T` cells, identity
comparison, invariant typing, and closure/dread sharing are live.
