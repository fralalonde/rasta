# Pattern matching

`match subject { pattern [if guard] => result, ... }` is an expression.

```rasta
let label = match n {
    0 => "zero",
    1 => "one",
    x if x < 0 => "negative",
    _ => "many",
};
```

Arms are tried top to bottom. The first matching pattern (with a true guard, if present)
produces the result. A match with no matching arm panics with `match: no arm matched`.
Commas separate arms; a trailing comma is allowed. The static checker validates pattern
constructors, payload arities, duplicate bindings, narrows arm bindings to payload or
field types, and checks exhaustiveness/reachability for closed subjects (`Bool`, `()`,
enums, declared unions, structs, tuples, and `Err`). Open subjects such as `Int`, `Text`,
untyped parameters, and `Dynamic` keep runtime fallback, so an open match can still panic
with `match: no arm matched` when no arm matches.

## Patterns

| Pattern | Matches |
|---|---|
| `_` | any value, binds nothing |
| lowercase name (`x`, `reason`) | any value, binds it immutably in the arm |
| literal: `42`, `-7`, `1.5`, `"text"`, `true`, `false`, `()` | equal value |
| uppercase name (`Low`) | constant from scope; commonly an enum variant (compare with `==`) |
| `Enum.Variant` / `Enum.Variant(...)` | enum variant from that enum type; enum payloads are empty |
| `Union.Variant` / `Union.Variant(p1, p2)` | declared union variant, destructuring its payloads in order |
| `Err` / `Err(p)` | any `Err` value or an `Err` whose payload matches `p` |
| `(p1, p2, ...)` | tuple of matching size with matching elements; `(p,)` singleton |
| `TypeName { field, other: p }` | struct of that type with matching field patterns; shorthand binds the field name |
| `p if guard` | pattern `p` plus a `Bool` guard evaluated with bindings from `p` |

- Binding names are immutable in the arm scope and follow `let` shadowing rules.
- Duplicate binding names in one pattern panic (`duplicate binding in pattern`).
- Union variant arity must match the declared payload count; mismatch panics.
- Matching a value against an unrelated enum/union/struct type simply fails and moves to
  the next arm.
- Lowercase names bind; uppercase names resolve as constants/paths. Use qualified paths
  for any variant whose name does not start uppercase.

## Examples

```rasta
union Shape { Point, Circle(Float), Rect(Float, Float) }

fn area(shape) {
    match shape {
        Shape.Point => 0.0,
        Shape.Circle(r) => 3.0 * r * r,
        Shape.Rect(w, h) => w * h,
    }
}

struct Point { x: Int, y: Int }

fn locate(v) {
    match v {
        Point { x: 0, y } => "y-axis " + y,
        Point { x, y: 0 } => "x-axis " + x,
        Point { x, y } => "(" + x + ", " + y + ")",
        _ => "other",
    }
}

fn orElse(value, fallback) {
    match value {
        Err(reason) => fallback,
        ok => ok,
    }
}
```

## Refutability

`_`, lowercase bindings, and plain single names are irrefutable; constructors, literals,
tuples, and structs may fail to match. Pattern typing, per-arm narrowing, closed-subject
exhaustiveness, and unreachable-arm diagnostics run before evaluation. Guards do not
contribute coverage. Open subjects keep the runtime matcher as fallback.
