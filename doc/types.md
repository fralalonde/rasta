# Types

Blunt overview. No inheritance anywhere. Closed world, clear rules.

## Built-in types

| Type | Values | Notes |
|---|---|---|
| `Int` | `42`, `-7` | 64-bit signed |
| `Float` | `3.14` | 64-bit; `Int` promotes in mixed math |
| `Bool` | `true`, `false` | no truthy numbers |
| `Text` | `"one love"` | UTF-16 text; `.length` |
| `Nada` | `nada` | absence value. No null. |
| `Clot` | caught `e` | error value, `.message` |
| `Wuk` | `wuk(x) { x }` | function value |

`nada` is not a hole and not null. A `wuk` or block with nothing to return gives `nada`.
A failure is not `nada`; it is a Clot. Optional values are unions: `T | Nada`.

## Composite types

- **Tuples**: `(T1, T2, ...)`; values `(a, b, ...)`; access `.0`, `.1`; size with `len`.
- **Structs**: nominal, closed fields. Declared with `struct Name { field: Type, ... }`.
  Construct with `Name { field: value, ... }`. Field access `.field`. No methods, no inheritance.
  Behavior comes from traits/interfaces.
- **Enums**: nominal, closed, ordered variants. Values are first-class. See [enums.md](enums.md).
- **Unions**: anonymous structural sums `A | B | C`. No declaration needed. See [unions.md](unions.md).
- **Value types**: `valahala Name { ... }` values by default; `ref T` explicit reference. See [valahala.md](valahala.md).
- **Functions**: `T1 -> T2 -> R`; arity checked at call sites. Generic functions via trait bounds.

## No inheritance

There is no `extends`, no subclass, no open class, no virtual-by-default hierarchy.

- Structs and enums are final.
- Enums have variants, not subtypes. A `Tide` is not an `Int`; `ord` is explicit.
- Traits do not inherit traits. Combine bounds with `+`: `T: Read + Write`.
- Interfaces do not form hierarchies. A function takes the exact interface contract it needs.
- Polymorphism comes in three clean forms:
  1. **Generic over a trait** — monomorphized, static dispatch, no vtable. See [traits.md](traits.md).
  2. **Union type** — one of a closed set of member types, narrowed with `is`. See [unions.md](unions.md).
  3. **Interface** — dynamic dispatch handle for one contract, no inheritance tree. See [traits.md](traits.md).

Composition beats hierarchy. Store fields; pass contracts.

## Equality and order

- `==`/`!=`: value equality for tuples, structs, enums, numbers (Int/Float promote), Text, Bool, Nada.
  Functions have identity equality. Mixing enum types or enum with non-enum = Clot/static error.
- `< <= > >=`: Int, Float, Text (lexicographic), and same-type enums (ordinal order).
  Other types = Clot/static error.
- Structs/tuples compare structurally. Fields all take part.

## Inference

Full Hindley-Milner for the core. Unions join branches and annotations; traits bound
generics; enums/tuples/structs are nominal/structural types. See [inference.md](inference.md).

No annotations required for ordinary wuks. Annotate at boundaries where a union or
interface is the point. Annotations are checked, never trusted blindly.

## Builtin schemes

```text
print : forall a. a -> Nada
len   : Text -> Int  |  (a, b) -> Int  // overloading resolved statically
ord   : Enum -> Int
succ  : E -> E        // E same enum type; Clot/static error at last
pred  : E -> E        // E same enum type; Clot/static error at first
+     : Int|Float math rules; Text + a -> Text
!= == : same type -> Bool (numeric Int/Float promotion allowed)
```

## Status — blunt

Runtime in bootstrap v0: all values above exist and behave as described. Static HM
checking, anonymous union annotations, trait/interface type checking, `is` narrowing, and
`valahala`/`ref` are designed here and in the linked docs; the bootstrap parser still
enforces syntax and runtime Clots. Design docs are contracts for the checker.
