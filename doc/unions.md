# Anonymous union types

No declaration, no wrapper type. Write the set inline:

```rasta
wuk show(x: Int | Text) -> Text {
    if x is Int { "number " + x } else { "text " + x }
}
```

`Int | Text` is an anonymous structural sum type. A value is in the union if its type is a
member. No nominal `Either`, no boxing ceremony in source.

## Rules

- **Member upcast**: `A <: A | B`; `B <: A | B`.
- **Join**: `join(A, B) = A | B` (flattened, deduped; `A | A = A`).
- **Commutative, associative, idempotent**: `A | B = B | A`; `(A | B) | C = A | B | C`.
- **Union to union**: `A | B <: C | D` iff every member of the left is a subtype of at least one member of the right.
- **No implicit downcast**: taking a union apart needs narrowing (`is`) or a checked cast; never guessing.
- **Nada is a member**: `T | Nada` is the no-null optional. `fix x = nada;` fits `Int | Nada`.
- **Enums are nominal members**: `Tide | Text` is two tags; `Tide` and `Slack` (same enum) are one.
- **Tuples/structs are members**: `(Int, Text) | Point`. Their equality stays structural.
- **Duplicate/nested unions flatten**. Type aliases are not needed for unions; write them inline.

## Constructing

A value becomes a union member by expected-type checking at a boundary, no wrapper call:

```rasta
wuk label(x: Int | Text) -> Text { ... }
label(7)        // Int <: Int | Text
label("irie")   // Text <: Int | Text
```

Branches join naturally:

```rasta
fix v = if hot { "fire" } else { 7 };   // Text | Int
```

If a binding is generalized, its inferred type can be a union of branch results. No `as` needed.
Where flow analysis cannot see the expected union, annotate the binding or parameter.

## Narrowing with `is`

`expr is T` is a `Bool` runtime tag test and a compile-time type refinement.

```rasta
wuk show(x: Int | Text) -> Text {
    if x is Int {
        "int: " + x              // x narrowed to Int
    } else {
        "text: " + x             // x narrowed to Text (remaining member)
    }
}
```

- In the true branch, `x` narrows to `T` (or `T` intersected with the union).
- In the false branch, `T` is removed from the union.
- When all but one member are removed, the remainder is narrowed; two-member unions
  narrow fully in else.
- Narrowing is flow-sensitive, lexical, no mutation escape: a `vary` reassigned inside
  a branch widens back after the assignment. Closures capture the narrowed view only
  while the binding is fixed.
- `is` on a non-union type is a static warning/error if impossible; runtime returns `Bool`
  for dynamic tests in bootstrap.
- In bootstrap v0 `is` is a reserved word; parser points here. Runtime check lands with
  the checker.

## Exhaustiveness

A chain `if x is A { } else if x is B { } else { }` over a union `A | B | ...` is
exhaustive once every member is handled. Final else on an exhausted union is unreachable
(static diagnostic) and `nada` is not inserted silently.

## Runtime shape

A union value is a tagged value: concrete member type tag + payload. No allocation
promise yet; bytecode backend can often erase tags via flow/narrowing. No null tag.
`nada` is just the `Nada` member.

## Why anonymous

- No `Either[Int, Text]` naming tax for local one-off sums.
- Function signatures say exactly what they accept: `Tide | Nada`, `Int | Text`.
- Nominal enums handle "these named cases"; anonymous unions handle "one of these types".
- Closed sets are visible at the type. No inheritance hierarchy needed.

## Status

Spec. Bootstrap v0 reserves `is` and has no type annotations enforced yet, but all member
types exist at runtime (Int, Float, Bool, Text, Nada, Clot, tuples, structs, enums, wuks).
HM + unions is milestone #1; `clot`/`bleed` effects and `is` narrowing follow.
