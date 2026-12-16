# Reflection

Rasta exposes runtime reflection through `reflect(value)` and the preferred postfix
method `value.reflect()`. It reflects both values and type handles (`Point.reflect()`,
`Tide.reflect()`, `Shape.reflect()`, `fnName.reflect()`).

```rasta
struct Point { x: Int, y: Int }
let p = Point { x: 1, y: 2 };
let info = p.reflect();

print(info.kind);          // struct
print(info.name);          // Point
print(info.field_count);   // 2
print(info.field_names);   // (x, y)
print(info.field_types);   // (Int, Int)
```

## Metadata fields

| Field | Type | Meaning |
|---|---|---|
| `kind` | `Text` | `unit`, `int`, `float`, `bool`, `text`, `fn`, `tuple`, `err`, `enum`, `struct`, `union`, `reflection`, `foreign`, `foreign_fn` |
| `name` | `Text` | type/value name (`Int`, `Point`, `Tide`, `Shape`, fn name, Java class name) |
| `arity` | `Int` | function parameter count; `0` for non-functions |
| `field_count` | `Int` | struct field count; `0` otherwise |
| `field_names` | Tuple or `()` | struct field names in declaration order |
| `field_types` | Tuple or `()` | struct field type texts in declaration order |
| `variant_count` | `Int` | enum/union variant count; `0` otherwise |
| `variant_names` | Tuple or `()` | enum/union variant names in declaration order |
| `variant_arities` | Tuple or `()` | union variant payload counts; empty for non-unions |
| `variant_types` | Tuple or `()` | union payload type tuples (unit variant gives `()`); empty for non-unions |

Empty metadata is `()`. Non-empty metadata is a tuple, printable and indexable with `.0`,
`.1`, ... and measurable with `len`.

## Examples

```rasta
union Shape { Point, Circle(Float), Rect(Float, Float) }
let u = Shape.Circle(1.5).reflect();
print(u.kind);            // union
print(u.variant_names);   // (Point, Circle, Rect)
print(u.variant_arities); // (0, 1, 2)
print(u.variant_types);   // ((), (Float,), (Float, Float))

fn add(a, b) { a + b }
let f = add.reflect();
print(f.kind + " " + f.name + " " + f.arity); // fn add 2
```

Foreign values expose kind `foreign` and the Java class name: `let r = javaClass("java.lang.StringBuilder").new().reflect(); print(r.kind); // foreign`.

## Compile-time reflection for compiler plugins

Runtime reflection is the first implementation of one metadata model. Compiler plugins
("macros") will consume the same kind/name/field/variant descriptor at compile time,
without executing the program: types, declarations, functions, and expressions are
available as structured values to plugin code. Runtime behavior stays the reference
semantics for that reflection graph.
