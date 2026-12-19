# Enums

First-class closed ordered enums. Not tagged unions: unions are anonymous and separate
(see [unions.md](unions.md)). An enum is a named finite ordered set of variants.

## Declare

```rasta
enum Tide { Low, Slack, High }
```

- `enum Name { Variant, Variant, ... }`, optionally with type parameters:
  `enum Mark<T> { A, B }`.
- At least one variant. Capitalized by convention, not required by lexer. Type parameters
  are placeholders instantiated by `Mark<Int>` annotations and variant expressions; no
  runtime payload is carried.
- Variants live in the current scope as immutable bindings. Also qualified: `Tide.Low`.
- Declared `union Name { ... }` also creates a companion tag enum `Name.Tag` with the same
  variant names and ordinals; `discriminant(unionValue)` returns its value. See
  [unions.md](unions.md).
- Duplicate variant, variant named like the enum, empty enum: syntax error.
- No inheritance. No payloads on variants. Closed set.

## Use

```rasta
let t = Slack;
print(t);              // Tide.Slack
print(Tide.High);      // Tide.High
print(ord(t));         // 1
print(succ(t));        // Tide.High
print(pred(High));     // Tide.Slack
print(Low < Slack);    // true
print(Low == Tide.Low); // true
```

Variants are ordinary values:

- assign to `let`/`mut`, pass to `fn`, return from `fn`, store in structs/tuples/unions
- compare with `== !=` and order with `< <= > >=` by ordinal inside the same enum type
- comparing different enum types or an enum with a non-enum is a panic (and static error later)
- `print` renders `Type.Variant`
- `ord(e)` → `Int` ordinal, 0-based
- `succ(e)` → next variant; past last = panic
- `pred(e)` → previous variant; before first = panic

## With structs and unions

```rasta
struct Window { tide: Tide, height: Int }

fn calm(w: Window | ()) -> Text {
    // planned narrowing: if w is Window { ... }
    if w is () { "quiet view" } else { "window open" }
}
```

Enums compose in anonymous unions inline: `Tide | ()`, `Tide | Text`.
A union of two enum types stays two tags; `is` tests the member type.

## Runtime shape (bootstrap)

`RastaEnumType(name, variants)` and `RastaEnumValue(type, variant, ordinal)`.
Value equality by type + variant. No object identity in the language sense.
Bytes/JVM layout: small int + type tag, optimized later when bytecode backend lands.

## Status

Live in bootstrap v0: lexer/parser `enum`, eval, qualified access, `ord`/`succ`/`pred`,
ordering/equality, display, examples. The HM checker gives every enum a nominal type and
rejects `ord(1)` / mixed compares at check time instead of run time; edge cases such as
`succ` past the last variant still panic at runtime.
