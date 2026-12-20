# Bitsets

A bitset is a compact fixed-domain set backed by a word mask. Rasta supports two
domains: a closed enum (including a union's companion tag enum) and a non-negative
integer range. Bitsets support membership, union, intersection, difference, equality,
iteration, and display.

## Domains and literals

A bitset type is written `bitset of Domain`:

- `bitset of Tide` is a set of `Tide` enum variants.
- `bitset of Shape.Tag` is a set of companion union tags.
- `bitset of 0..63` is a set of integers in the inclusive range 0 through 63.

The range domain must use non-negative literal bounds with a width between 1 and 4096.

Bitset literals use square brackets:

```rasta
enum Tide { Low, Slack, High }

let rough: bitset of Tide = [Low, High];
let active: bitset of 0..63 = [0, 5, 63];
```

Enum literals such as `[Low, Slack]` infer their shared enum domain when no annotation is
present. Numeric literals such as `[1, 2]` and the empty literal `[]` need an expected
bitset type from an annotation, parameter, struct field, or matching operand:

```rasta
fn includesOne(bits: bitset of 0..63) {
    print(1 in bits);
}

includesOne([1, 2]);
```

## Operations

```rasta
enum Tide { Low, Slack, High }

fn main() {
    let rough: bitset of Tide = [Low, High];
    print(High in rough);          // true
    print(rough | [Slack]);        // [Tide.Low, Tide.Slack, Tide.High]
    print(rough & [High]);         // [Tide.High]
    print(rough - [Low]);          // [Tide.High]
    print(rough == [Low, High]);   // true

    for tide in rough {
        print(tide);
    }
}
```

The supported operators are:

- `element in bits` tests membership and returns `Bool`.
- `a | b` returns the union of two bitsets.
- `a & b` returns their intersection.
- `a - b` returns the difference.
- `a == b` and `a != b` compare two bitsets.

Both operands of a binary bitset operator must have the same domain. Mixing domains, using
a non-member element with `in`, or supplying out-of-range literals is rejected by the type
checker with a located diagnostic.

For enum domains, `for` yields enum values in ordinal order. For range domains, it yields
`Int` values in ascending order. `print` renders enum bitsets with variant names and range
bitsets with integers.

## Companion union tags

Every declared union has a companion ordered enum `Name.Tag`. Because the tag enum is an
ordinary enum, it works directly as a bitset domain:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

fn main() {
    let areaTags: bitset of Shape.Tag = [Shape.Tag.Circle, Shape.Tag.Rect];
    let shape = Shape.Circle(2.0);
    print(discriminant(shape) in areaTags);   // true
    print(shape.discriminant() in areaTags);  // true
}
```

`discriminant(value)` returns the active variant as a `Shape.Tag` value, so bitsets can
classify union values by variant without writing a match. `shape.discriminant()` is the
same operation in postfix form.

## Representation and checking

The runtime stores enum ordinals and integer ranges in compact word masks rather than
general-purpose sets. The type checker resolves enum domains, including union tag enums,
and range domains, tracks the domain through operators and iteration, and checks literal
elements against the expected domain. Empty and numeric literals need a contextual bitset
type so their domain is unambiguous.

## Summary

- `bitset of Enum` and `bitset of min..max` model compact fixed-domain sets.
- Literals use `[...]` and take their domain from elements or context.
- `in`, `|`, `&`, `-`, `==`, `!=`, and `for` operate on matching domains.
- Union tag enums connect declared unions to bitsets through `discriminant`.

Next, [Structured concurrency with dreads](dreads.md) covers Rasta's task scopes.
