# Valahala

Value types on the JVM. Valhalla, Rasta spelling. Values by default; references only when
you ask. No hidden identity. No null.

## Idea

Java makes every object a reference on the heap by default. Rasta flips it:

- **Value** = inline data. Copy on assignment. No identity. `==` compares contents.
- **`ref`** = explicit reference. Identity matters. Non-null by construction.

JVM basis: Project Valhalla value classes (inline classes, flattened arrays, no monitor,
no identity). Rasta targets a JVM with Valhalla. If the target JDK does not ship it yet,
compiler lowers `valahala` to records/flat arrays best effort — semantics stay, performance
waits. No lying about what the JVM gives.

## Draft syntax

```rasta
valahala Point {
    x: Int
    y: Int
}

fi p = Point(1, 2);       // value. inline when JVM allows. copy = value copy.
vary q = p;
q = Point(9, 9);          // p still (1, 2)

ref Point anchor = Point(0, 0);   // explicit reference, identity matters
```

- `valahala` = value record/type. Fields via `p.x` (planned).
- `ref T` = reference type. Heap identity. `==` on refs? identity; values compare content.
- No `null` for either. A `ref` always points. "Maybe" is `Maybe[T]` (planned), not null.
- Arrays/lists of `valahala` flatten (when JVM supports). `List[Point]` unboxed.

## JVM mapping (planned)

| Rasta | JVM |
|---|---|
| `valahala Point { ... }` | value class (`@JvmInline` style / Valhalla value class) |
| `Point` field/param | flattened inline storage |
| `ref Point` | ordinary heap reference, non-null enforced by compiler |
| `Maybe[Point]` | tagged union, null-free |

No `null` literal in Rasta. Interop with Java null at `babylon` boundary is a Clot, not silent.
`babylon` is reserved wordplay for unsafe/interop — not live.

## Status — blunt

**Not live in bootstrap v0.** `valahala` and `ref` are reserved tokens. Parser tells you
so with this doc. Runtime has no `null`; `nada` is the absence value; no optionals yet.

Order: HM types → `valahala`/`ref` in checker → bytecode lowering → `Maybe[T]`.
