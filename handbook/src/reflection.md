# Reflection

Rasta exposes runtime metadata through `value.reflect()` and the equivalent
`reflect(value)`. Reflection works on ordinary values, type handles, functions, and
foreign handles, and returns an ordinary structural record whose fields are typed values.

## Reading metadata

```rasta
struct Point { x: Int, y: Int }
enum Tide { Low, Slack, High }

fn greet(name) { "hello " + name }

fn main() {
    let point = Point { x: 1, y: 2 };
    let info = point.reflect();

    print(info.kind);          // struct
    print(info.name);          // Point
    print(info.field_count);   // 2
    print(info.field_names);   // (x, y)
    print(info.field_types);   // (Int, Int)

    print(greet.reflect().kind);   // fn
    print(greet.reflect().name);   // greet
    print(greet.reflect().arity);  // 1
}
```

`reflect` is a builtin and a postfix method. `value.reflect()`, `reflect(value)`,
`Tide.reflect()`, `Point.reflect()`, `Shape.reflect()`, and `fnName.reflect()` all follow
the same metadata model.

## Metadata fields

| Field | Type | Meaning |
|---|---|---|
| `kind` | `Text` | `unit`, `int`, `float`, `bool`, `text`, `fn`, `tuple`, `err`, `enum`, `struct`, `union`, `reflection`, `foreign`, or `foreign_fn` |
| `name` | `Text` | Type or value name: `Int`, `Point`, `Tide`, `Shape`, a function name, a Java class name |
| `arity` | `Int` | Function parameter count; `0` for non-functions |
| `field_count` | `Int` | Struct field count; `0` for other kinds |
| `field_names` | Tuple or `()` | Struct field names in declaration order |
| `field_types` | Tuple or `()` | Struct field type names in declaration order |
| `variant_count` | `Int` | Enum or union variant count; `0` for other kinds |
| `variant_names` | Tuple or `()` | Enum or union variant names in declaration order |
| `variant_arities` | Tuple or `()` | Union variant payload counts |
| `variant_types` | Tuple or `()` | Union payload type tuples; unit variants contribute `()` |

Empty metadata fields are `()`. Non-empty metadata is a tuple: printable, indexable with
`.0` and `.1`, and measurable with `len`.

## Enums, unions, and primitives

Union metadata reports each variant's name, payload count, and payload type:

```rasta
union Shape { Point, Circle(Float), Rect(Float, Float) }

fn main() {
    let info = Shape.Circle(1.5).reflect();
    print(info.kind);              // union
    print(info.name);              // Shape
    print(info.variant_count);     // 3
    print(info.variant_names);     // (Point, Circle, Rect)
    print(info.variant_arities);   // (0, 1, 2)
    print(info.variant_types);     // ((), (Float,), (Float, Float))
}
```

Primitives and functions expose their own kinds and names:

```rasta
print(42.reflect().kind);          // int
print("text".reflect().kind);      // text
print((1, "a").reflect().kind);    // tuple
print(Err("bad").reflect().kind);  // err
```

Foreign values have kind `foreign` and carry the Java class name. Foreign functions, when
present, use kind `foreign_fn`.

## Compile-time reflection

Runtime reflection is the reference metadata model. The same `kind`, `name`, `field*`, and
`variant*` descriptors are designed for compile-time reflection in compiler plugins, where
types, declarations, functions, and expressions can be inspected as structured values
without running the program. Compiler plugins are future work; the metadata schema is
shared by design so runtime and compile-time reflection stay consistent.

## Summary

- `value.reflect()` returns a structural metadata record for Rasta values, type handles,
  functions, and foreign handles.
- Fields describe kind, name, arity, struct fields, and enum/union variants.
- Runtime reflection is implemented today and shares its metadata model with planned
  compile-time reflection.

Next, [Testing](testing.md) shows how to write and run tests for Rasta programs.
