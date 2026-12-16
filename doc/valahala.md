# Valahala

Value types on the JVM. Values by default; references only when you ask. No hidden
identity. No null.

## Idea

- **Value** = inline data. Copy on assignment. No identity. `==` compares contents.
- **`ref`** = explicit reference. Identity matters. Non-null by construction.

JVM basis: value classes (inline classes, flattened arrays, no monitor, no identity).
Rasta targets a JVM with value classes. If the target JDK does not ship them yet, the
compiler lowers `valahala` to records/flat arrays best effort — semantics stay,
performance waits. No lying about what the JVM gives.

## Draft syntax

```rasta
valahala Point {
    x: Int
    y: Int
}

fix p = Point { x: 1, y: 2 };    // value. inline when JVM allows. copy = value copy.
vary q = p;
q = Point { x: 9, y: 9 };        // p still (1, 2)

ref Point anchor = Point { x: 0, y: 0 };   // explicit reference, identity matters
```

- `valahala` = value record/type. Fields via `p.x` (design).
- `ref T` = reference type. Heap identity.
- No `null` for either. A `ref` always points. Optional is `Maybe[T]` = `T | Nada` (design).
- Arrays/lists of `valahala` flatten when JVM supports them.

## JVM mapping (design)

| Rasta | JVM |
|---|---|
| `valahala Point { ... }` | value class |
| `Point` field/param | flattened inline storage |
| `ref Point` | ordinary heap reference, non-null enforced by compiler |
| T union Nada | tagged union, null-free |

No `null` literal in Rasta. Host null at an interop boundary is a Clot, not silent.

## Status — blunt

**Not live in bootstrap v0.** `valahala` and `ref` are reserved tokens; parser tells you
so with this doc. Runtime has no `null`; `nada` is the absence value.

Order: HM types → `valahala`/`ref` in checker → bytecode lowering → optional unions.
