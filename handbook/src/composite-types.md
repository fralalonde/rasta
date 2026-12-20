# Composite types

Rasta builds its data model from tuples, structs, enums, declared unions, and anonymous
unions. All of them are closed, and none of them use inheritance. This chapter introduces
their syntax and runtime behavior; generics appear in
[Generics, traits, and interfaces](generics-traits-interfaces.md).

## Tuples

A tuple groups a fixed number of values by position:

```rasta
let pair = (1, "love");
print(pair.0);          // 1
print(pair.1);          // love
print(len(pair));       // 2

let nested = ((1, 2), (3, 4));
print(nested.1.1);      // 4

let one = (42,);        // singleton tuple
print(one.0);           // 42
```

- Tuple values are written `(e1, e2, ...)`; a single element requires the trailing comma.
  `()` is the unit value, not an empty tuple.
- Element access uses `.0`, `.1`, and so on, and indices must be literal constants within
  the tuple's length.
- Tuples are immutable. To update an element, build a new tuple.
- Equality and ordering of members are structural: two tuples are equal when their sizes
  and elements are equal.
- `len(tuple)` returns the element count; `len(text)` returns text length.

## Structs

A struct is a nominal record with named fields:

```rasta
struct Point { x: Int, y: Int }

let p = Point { x: 1, y: 2 };
print(p.x + p.y);              // 3
print(p);                      // Point { x: 1, y: 2 }
print(p == Point { x: 1, y: 2 });   // true
```

- `struct Name { field: Type, ... }` declares a closed field set.
- A struct literal `Name { field: value, ... }` must supply every field exactly once;
  missing or unknown fields are errors.
- Fields are read with `.field`. Struct fields are immutable: reassign a `mut` binding
  with a new struct value to change data.
- Structs are nominal and final. Field names and types define the constructor, and
  equality compares every field structurally.
- Structs have no methods or inheritance. Behavior is supplied with traits and interfaces.
- Fields can hold any Rasta type, including tuples, unions, functions, and references:

```rasta
struct Config {
    name: Text,
    retry: Int | (),
    handler: Int -> Text,
}
```

## Enums

An enum is a closed, ordered set of scalar variants:

```rasta
enum Tide { Low, Slack, High }

let t = Slack;
print(t);              // Tide.Slack
print(Tide.High);      // Tide.High
print(ord(t));         // 1
print(succ(t));        // Tide.High
print(pred(High));     // Tide.Slack
print(Low < Slack);    // true
```

- `enum Name { Variant, ... }` declares a nominal ordered type. Variant names are
  capitalized by convention.
- Variants are values of the enum type. They are available unqualified in the declaring
  scope and qualified as `Name.Variant`.
- `ord(e)` returns the zero-based ordinal, `succ(e)` the next variant, and `pred(e)` the
  previous one. `succ` on the last variant and `pred` on the first panic.
- Comparison `<`, `<=`, `>`, `>=` works between values of the same enum type in variant
  order. Comparing two different enum types is rejected or panics.
- Enums carry no payloads. Declared unions carry payloads and are the next form.
- Enums are first-class: assign them, pass them to functions, return them, and store them
  in structs and tuples.

```rasta
enum Tide { Low, Slack, High }
struct Window { tide: Tide, height: Int }

fn taller(window, by) {
    Window { tide: window.tide, height: window.height + by }
}

let w = Window { tide: Slack, height: 3 };
print(taller(w, 2));   // Window { tide: Tide.Slack, height: 5 }
```

## Declared unions

A declared union is a nominal tagged sum whose variants may carry payloads:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

let p = Shape.Point;
let c = Shape.Circle(1.5);
let r = Shape.Rect(2.0, 3.0);

print(p);   // Shape.Point
print(c);   // Shape.Circle(1.5)
print(r);   // Shape.Rect(2.0, 3.0)
```

- `union Name { Variant, Variant(Type, ...), ... }` declares a closed set of variants with
  declaration order defining their ordinals.
- A payload-free variant such as `Shape.Point` is a value of the union type.
- A payload variant such as `Shape.Circle` is a constructor function taking its declared
  payload arity. Wrong arity is rejected by the checker where known and panics at runtime.
- Payloads are immutable. Equality compares the active variant and all payloads
  structurally, and display renders the union, variant, and payloads.
- Variants share the union's name when constructed or matched:
  `Shape.Circle(r)`, `Shape.Rect(w, h)`.

Every declared union has a companion ordered enum named `Name.Tag` with the same variant
names and ordinals. The builtin `discriminant(value)` returns the active variant as a tag:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

let c = Shape.Circle(1.5);
let tag = discriminant(c);               // Shape.Tag.Circle
print(tag);                              // Shape.Tag.Circle
print(ord(tag));                         // 1
print(tag == Shape.Tag.Circle);          // true
print(c.discriminant().ord());           // 1, postfix call
```

Because `Shape.Tag` is a normal enum, it can be compared, ordered, stored, printed, and
used as the domain of a bitset.

Use `match` to read payloads:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

fn area(shape) {
    match shape {
        Shape.Point => 0.0,
        Shape.Circle(r) => 3.0 * r * r,
        Shape.Rect(w, h) => w * h,
    }
}

print(area(Shape.Circle(2.0)));   // 12.0
print(area(Shape.Rect(2.0, 3.0)));   // 6.0
```

Unions can be recursive and can carry any payload type:

```rasta
union Expr {
    Lit(Int),
    Neg(Expr),
    Add(Expr, Expr),
}

print(Expr.Add(Expr.Lit(20), Expr.Lit(22)));
```

### Implementation note

On the JVM, declared unions are represented with sealed interfaces and records, one
implementation per variant. The type checker treats variants as closed, which enables
exhaustive pattern checking. See the [unions reference](https://github.com/fralalonde/rasta/blob/main/doc/unions.md)
for the runtime representation.

## Anonymous unions

An anonymous union is an inline structural choice between types: `A | B`. It needs no
declaration and no wrapper:

```rasta
fn show(value: Int | Text) -> Text {
    if value is Int {
        "int: " + value
    } else {
        "text: " + value
    }
}

print(show(7));       // int: 7
print(show("love"));  // text: love
```

- Any member type fits the union at an expected boundary: passing an argument, returning
  from an annotated function, assigning to an annotated binding, or storing in a field.
- Unannotated branches that return different types join into a union. The expression
  `if hot { "fire" } else { 7 }` has type `Text | Int`.
- Unions are flattened, deduplicated, and treated as sets of member types:
  `Int | Text` accepts either, and `A | A` is simply `A`.
- Narrowing uses `is`. In the true branch of `if value is Int`, `value` narrows to `Int`;
  in the false branch, `Int` is removed from its type. When one member remains, the value
  has that type.
- Narrowing is flow-sensitive. Reassigning a narrowed `mut` binding widens it back to its
  declared union type.
- `T | ()` is the ordinary optional value. `T | Err<E>` is an ordinary fallible result.
- No declaration is required, and duplicate or nested unions flatten automatically.

Anonymous unions and declared unions fit different jobs: declared unions give names and
payloads to cases of one type, while anonymous unions state that a position accepts one
of several unrelated types. Enums cover closed ordered scalar sets without payloads.

## Printing and equality

Tuples, structs, enums, declared unions, and anonymous unions all have value semantics:

```rasta
struct Point { x: Int, y: Int }
enum Tide { Low, Slack, High }
union Shape { Point, Circle(Float) }

print((1, "a"));                    // (1, a)
print(Point { x: 1, y: 2 });        // Point { x: 1, y: 2 }
print(Tide.Slack);                  // Tide.Slack
print(Shape.Circle(1.5));           // Shape.Circle(1.5)
```

`==` and `!=` compare structurally for tuples and structs, by type and variant for enums
and declared unions, and by member for anonymous unions. Functions and `ref T` cells compare
by identity.

## Summary

- Tuples are immutable positional products with `.0`, `.1`, ... access and `len`.
- Structs are nominal closed records with named fields and no inheritance.
- Enums are closed ordered scalar values with `ord`, `succ`, and `pred`.
- Declared unions are nominal tagged sums with payloads and a companion `Name.Tag` enum.
- Anonymous unions are inline structural choices narrowed with `is`.

Next, [Pattern matching](pattern-matching.md) shows how to inspect these values safely and
exhaustively.
