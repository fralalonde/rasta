# Pattern matching

`match` inspects a value and chooses an arm by pattern. It is an expression, so it can
appear anywhere a value is expected. Pattern matching works with literals, bindings,
enums, declared unions, tuples, structs, `Err`, and guards.

## Basic syntax

```rasta
fn label(n) {
    match n {
        0 => "zero",
        1 => "one",
        x if x < 0 => "negative",
        _ => "many",
    }
}

print(label(0));    // zero
print(label(-3));   // negative
print(label(42));   // many
```

Arms are tried from top to bottom. The first pattern that matches and whose optional
guard evaluates to `true` produces that arm's result. Commas separate arms, and a trailing
comma is allowed. If no arm matches, the program panics with `match: no arm matched`.

The examples in this chapter use `match` as a statement or as the return expression of a
function:

```rasta
fn describe(n) {
    match n {
        0 => "zero",
        x if x < 0 => "negative",
        x if x > 100 => "large",
        _ => "between 1 and 100",
    }
}

print(describe(0));     // zero
print(describe(-3));    // negative
print(describe(42));    // between 1 and 100
```

## Patterns

| Pattern | What it matches |
|---|---|
| `_` | Any value; binds nothing |
| `name` (lowercase) | Any value; binds it immutably in the arm |
| `42`, `-7`, `1.5`, `"text"`, `true`, `false`, `()` | That literal value |
| `Constant` (uppercase) | A constant from scope, such as an enum variant, compared with `==` |
| `Enum.Variant` / `Enum.Variant(...)` | That enum variant (enums have no payloads) |
| `Union.Variant` / `Union.Variant(p1, ...)` | A declared union variant, destructuring payloads in order |
| `Err` / `Err(p)` | Any `Err` value, or an `Err` whose payload matches `p` |
| `(p1, p2, ...)` | A tuple of the same size whose elements match each pattern |
| `StructName { field, other: p }` | A struct of that type whose fields match; bare `field` binds it |
| `p if guard` | Pattern `p` when `guard` evaluates to `Bool` true using `p`'s bindings |

Bindings inside an arm are immutable and follow ordinary shadowing rules. Duplicate
binding names in one pattern are errors, and a declared union variant pattern must match
the variant's payload arity.

## Literal and constant patterns

Literal patterns compare with equality:

```rasta
fn season(month) {
    match month {
        "winter" => "cold",
        "summer" => "warm",
        _ => "between",
    }
}
```

A lowercase name binds the whole subject, while an uppercase name resolves a constant in
scope. This is why enum variants can be matched directly after being imported or
declared:

```rasta
enum Tide { Low, Slack, High }

fn tideLabel(t) {
    match t {
        Low => "low",
        Slack => "slack",
        High => "high",
    }
}
```

## Matching declared unions

Payload variants destructure their fields in declaration order:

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

print(area(Shape.Circle(2.0)));      // 12.0
print(area(Shape.Rect(2.0, 3.0)));   // 6.0
```

The type checker knows that `shape` is a closed `Shape`, verifies that each payload
pattern has the right arity, and checks that the arms cover every variant. A missing arm
is reported as a compile-time error, and an arm that can never be reached is reported as
unreachable.

Generic unions, such as `Option<T>` and `List<T>`, are matched the same way:

```rasta
union Option<T> { Some(T), None }

fn orZero(o: Option<Int>) -> Int {
    match o {
        Option.Some(value) => value,
        Option.None => 0,
    }
}

print(orZero(Option.Some(42)));   // 42
print(orZero(Option.None));       // 0
```

## Matching structs and tuples

Struct patterns match nominal structs by field names. A bare field name binds that field;
`field: pattern` matches it against a nested pattern:

```rasta
struct Point { x: Int, y: Int }

fn locate(value) {
    match value {
        Point { x: 0, y } => "on y-axis at " + y,
        Point { x, y: 0 } => "on x-axis at " + x,
        Point { x, y } => "at (" + x + ", " + y + ")",
        _ => "other",
    }
}

print(locate(Point { x: 0, y: 5 }));   // on y-axis at 5
print(locate(Point { x: 7, y: 0 }));   // on x-axis at 7
print(locate(Point { x: 3, y: 4 }));   // at (3, 4)
```

Tuple patterns match by position and size:

```rasta
fn classify(pair) {
    match pair {
        (0, 0) => "origin",
        (0, y) => "y-axis " + y,
        (x, 0) => "x-axis " + x,
        (x, y) => "point " + x + ", " + y,
    }
}

print(classify((0, 3)));   // y-axis 3
```

## Matching errors

`Err(p)` matches an error payload, and a plain binding or wildcard covers the success side
of a union:

```rasta
fn orElse(value, fallback) {
    match value {
        Err(reason) => fallback,
        ok => ok,
    }
}

print(orElse(Err("nope"), 99));   // 99
print(orElse(7, 99));             // 7
```

When the subject is `Int | Err<Text>`, the checker treats the error alternative as closed
and requires coverage of `Err(...)` as well as the success member. For an error payload
that is itself a union, expose it to the arm's binding and narrow it with `is` or a nested
pattern:

```rasta
fn describeError(value) {
    match value {
        Err(reason) => if reason is Text { "text: " + reason } else { reason },
        ok => ok,
    }
}
```

## Guards

A guard is a `Bool` expression evaluated after the pattern matches. Bindings introduced
by the pattern are in scope in the guard and the arm body:

```rasta
fn size(r) {
    match r {
        x if x < 0.0 => "negative",
        x if x < 1.0 => "small",
        x if x < 10.0 => "medium",
        _ => "large",
    }
}
```

Guards do not contribute to exhaustiveness checking. A closed subject still needs arms
that cover all cases without relying on guards.

## Exhaustiveness and reachability

For closed subjects — `Bool`, `()`, enums, declared unions, structs, tuples, and `Err` —
the type checker verifies that every value is matched and reports unreachable arms.
`_` and lowercase bindings match any remaining value. For open subjects such as `Int`,
`Text`, unannotated parameters, and `Dynamic`, coverage stays open and the runtime matcher
answers remaining cases; a program that reaches the end of such a match panics with
`match: no arm matched`.

`match` and `is` both work with anonymous unions. `is` narrowing in `if`/`else` is often
clearer for two-way choices, while `match` is clearer when several shapes or cases need
different handling:

```rasta
fn show(value: Int | Text) -> Text {
    if value is Int {
        "int " + value
    } else {
        "text " + value
    }
}

print(show(7));       // int 7
print(show("love"));  // text love
```

## Summary

- `match` chooses the first matching pattern arm and produces a value.
- Patterns cover literals, bindings, enum and union variants, `Err`, tuples, structs, and
  guarded arms.
- Closed subjects are checked for exhaustiveness and reachability before execution; open
  subjects retain a runtime fallback.
- Payload bindings are narrowed to their declared types and can be refined further with
  `is` or nested patterns.

Next, [Types and inference](types-and-inference.md) explains how the checker discovers and
verifies these types.
