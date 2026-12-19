# Unions

Two related forms:

- **Declared unions** — nominal tagged unions with payload variants. Live in bootstrap v0.
- **Anonymous unions** — inline structural sums `A | B`. Type-system design.

## Declared unions (`union`)

Keyword `union` declares a closed nominal tagged union with payload variants:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

let p = Shape.Point;              // payload-free unit variant
let c = Shape.Circle(1.5);        // constructor call
let r = Shape.Rect(2.0, 3.0);     // multiple payloads
```

- Variants live on the union name: `Shape.Point` is a unit variant value.
  A payload variant like `Shape.Circle` is a constructor function taking its arity.
- Declaration order gives each variant an ordinal `0..n-1`.
- Values carry type + active variant + payload. Equality compares all three structurally;
  `print` renders `Shape.Circle(1.5)` / `Shape.Point`.
- Variants are unique; a variant sharing the union name, an empty variant list, or empty
  payload parens is a syntax error. Payload types are parsed as type token runs for now
  (`Float`, `Int | Text`, `(Int, Text)`, `Expr`).
- Recursive declarations work for construction because values are nominal runtime
  references, e.g. `union Expr { Lit(Int), Neg(Expr) }`, `Expr.Neg(Expr.Lit(5))`.
- Generic unions declare type parameters after the name:
  `union Option<T> { Some(T), None }`, `union List<T> { Nil, Cons(T, List<T>) }`.
  Annotations use `Option<Int>` / `List<Text>`; constructors (`Option.Some(1)`),
  unit variants (`Option.None`), `is` tests, and pattern bindings instantiate and infer
  type arguments. Recursive payloads write the arguments (`List<T>`). Companion tags stay
  nominal (`Option.Tag`), and runtime erases generic arguments while keeping the union
  shape and payload arity.

### Companion tag enum and `discriminant()`

Every declared union has a companion tag enum named `Name.Tag` with the same variant names
and ordinals. `discriminant(value)` bridges a union value to its tag enum:

```rasta
let tag = discriminant(c);               // Shape.Tag.Circle
print(tag);                              // Shape.Tag.Circle
print(ord(tag));                         // 1
print(tag == Shape.Tag.Circle);          // true
print(discriminant(r) == Shape.Tag.Rect); // true
```

`Shape.Tag` is a normal ordered enum: compare with `== != < <= > >=`, convert with `ord`,
step with `succ`/`pred`, pass to fns, store in structs/tuples. `discriminant` on a
non-union value panics.

### Implementation: sealed interfaces

The JVM lowering uses sealed interfaces: a declared `union Shape` becomes a sealed
interface `Shape` with one permitted implementation type/record per variant
(`Point`, `Circle(Float)`, `Rect(Float, Float)`). Each variant record carries the
variant payload fields. This gives exhaustive closed sums with pattern matching and switch
exhaustiveness on the JVM.

The bootstrap runtime mirrors this with Java's sealed interface hierarchy:
`RastaUnionValue permits RastaUnionUnit, RastaUnionTuple`. Payload-free variants are
`RastaUnionUnit`; tuple-payload variants are immutable `RastaUnionTuple` records.
`RastaUnionType` holds variant metadata and the companion tag enum definition.

### Payload access

Construction, equality, display, `discriminant`, and pattern matching are live:

```rasta
fn describe(shape) {
    match shape {
        Shape.Point => "point",
        Shape.Circle(r) => "circle " + r,
        Shape.Rect(w, h) => "rect " + w + "x" + h,
    }
}
```

Pattern matching destructures payloads in declaration order and checks arity. See
[patterns.md](patterns.md). `shape.discriminant()` (postfix method syntax) returns the
companion tag enum value.

## Anonymous unions

No declaration, no wrapper type. Write the set inline:

```rasta
fn show(x: Int | Text) -> Text {
    if x is Int { "number " + x } else { "text " + x }
}
```

`Int | Text` is an anonymous structural sum type. A value is in the union if its type is a
member. No nominal wrapper needed.

### Rules

- **Member upcast**: `A <: A | B`; `B <: A | B`.
- **Join**: `join(A, B) = A | B` (flattened, deduped; `A | A = A`).
- **Commutative, associative, idempotent**: `A | B = B | A`; `(A | B) | C = A | B | C`.
- **Union to union**: `A | B <: C | D` iff every member of the left is a subtype of at least one member of the right.
- **Explicit downcast**: taking a union apart uses narrowing (`is`) or `!` unwrapping for `Err`.
- **`()` is a member**: `T | ()` is the present-optional union. `let x = ();` fits `Int | ()`.
- **Enums are nominal members**: `Tide | Text` is two tags; `Tide` and `Slack` (same enum) are one.
- **Declared unions are nominal members**: `Shape | Text`. Their own variants live under `Shape`.
- **Tuples/structs are members**: `(Int, Text) | Point`. Their equality stays structural.
- **Duplicate/nested unions flatten**. Type aliases are not needed for unions; write them inline.

### Constructing

A value becomes a union member by expected-type checking at a boundary, no wrapper call:

```rasta
fn label(x: Int | Text) -> Text { ... }
label(7)        // Int <: Int | Text
label("irie")   // Text <: Int | Text
```

Branches join naturally:

```rasta
let v = if hot { "fire" } else { 7 };   // Text | Int
```

Where flow analysis needs the union, annotate the binding or parameter.

### Narrowing with `is`

`expr is T` is a `Bool` runtime tag test and a compile-time type refinement.

```rasta
fn show(x: Int | Text) -> Text {
    if x is Int {
        "int: " + x              // x narrowed to Int
    } else {
        "text: " + x             // x narrowed to Text (remaining member)
    }
}
```

- In the true branch, `x` narrows to `T` (or `T` intersected with the union).
- In the false branch, `T` is removed from the union.
- When all but one member are removed, the remainder is narrowed.
- Narrowing is flow-sensitive, lexical, no mutation escape: a `mut` reassigned inside
  a branch widens back after the assignment.
- Exhaustive chains remove handled members; `()` is inserted only where the type says unit.
- `is` is live: it compiles to a runtime tag test and narrows immutable bindings in
  `if`/`else` branches. Reassigning a narrowed `mut` binding widens it back to its
  declared union type.

### Runtime shape

An anonymous union value is a tagged value: concrete member type tag + payload. `()` is
just the unit member. `Err<E>` is a normal nominal wrapper member (`.value` payload).
Bytecode backend can erase tags via flow/narrowing.

## Why anonymous unions

- One-off sums avoid a naming tax: `Int | Text` in place.
- Signatures state exact accepted sets: `Tide | ()`, `Int | Text`.
- Nominal `enum` handles named ordered scalars; declared `union` handles named variants
  with payloads; anonymous unions handle "one of these types" inline.

## Status

Live in bootstrap v0: `union` declarations with unit and tuple variants, constructors,
structural equality, display, companion `Name.Tag` enums, `discriminant(value)`, `Err`
values, `!` unwrap, pattern matching with payload destructuring, postfix method calls,
anonymous union annotations and joins, statically checked subtyping, and `is` narrowing
at runtime and compile time.
