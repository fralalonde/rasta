# Types and inference

Rasta checks programs statically before they run. The type checker uses full
[Hindley–Milner](https://en.wikipedia.org/wiki/Hindley%E2%80%93Milner_type_system)
inference, so annotations are optional while still enforcing principal types. This
chapter explains the type system, how inference behaves, and how to annotate boundaries.

## Static checks

The checker runs in every execution and editor path:

```sh
rasta check file.rasta
rasta file.rasta
jah check
jah run
rastac check file.rasta
```

It validates the module graph, checks imports and visibility, infers and verifies types,
checks pattern coverage, and reports diagnostics with `file:line:col` locations. Syntax
and type errors stop execution before a program starts.

A diagnostic names the problem and the expected and actual types. For example, if a
function inferred the type `Int -> Text`, passing text to it is rejected with a message
such as:

```text
error: example.rasta:2:6: argument 1 of render: expected Int, got Text
```

The checker reports the first error it finds and stops, keeping diagnostics focused.

## Built-in and composite types

The built-in types are `Int`, `Float`, `Bool`, `Text`, and `()`:

- `Int` is a 64-bit signed integer.
- `Float` is a 64-bit floating-point number.
- `Bool` has values `true` and `false` and is required by conditions, guards, `!`, `&&`,
  and `||`.
- `Text` is a string; `text.length` returns its length.
- `()` is the unit value and unit type. Quiet blocks and missing `else` branches produce
  `()`.

Composite types are covered in the preceding chapters:

- Tuples `(T1, T2, ...)` are positional products.
- Structs `Name` are nominal closed records with named fields.
- Enums `Name` are nominal closed ordered scalar sets.
- Declared unions `Name` are nominal closed tagged sums; generic declarations accept type
  arguments such as `Option<Int>`.
- Anonymous unions `A | B` are structural choices between member types.
- Functions have types written with arrows: `T -> R`, or `T1 -> T2 -> R` for multiple
  arguments.
- `Err<E>` is the error wrapper type carried in unions.
- `ref T` is an explicit mutable cell holding a `T`.
- `bitset of Enum` and `bitset of 0..N` are fixed-domain bitset types.
- `Dynamic` is used at boundaries where the checker has no static foreign type, such as
  Java objects reached through non-literal class names.

There is no inheritance hierarchy. Subtyping exists only for union membership (`A` fits
`A | B`), numeric promotion (`Int` widens to `Float` in mixed arithmetic), and interface
coercion at expected boundaries.

## How annotations work

Annotations are optional on bindings, function parameters, function results, struct
fields, union payloads, and trait/interface methods:

```rasta
fn add(a: Int, b: Int) -> Int {
    a + b
}

let answer: Int = add(20, 22);
print(answer);   // 42
```

Annotations and inference are checked against each other. Declaring `let answer: Text =
42;` is an error, and `fn render() -> Int { "text" }` is rejected.

Use annotations where they document an intended boundary, especially when a parameter
should accept a union or interface:

```rasta
fn show(value: Int | Text) -> Text {
    if value is Int { "int: " + value } else { "text: " + value }
}
```

Inside a function without annotations, the inferred type is still principal. A function
such as `fn square(x) { x * x }` infers numeric behavior and rejects strings at call sites.

## Inference rules

The checker uses Damas–Milner inference with unification and union joins:

- A `let` binding infers its initializer's type and generalizes free type variables, so
  polymorphic values can be used at several types. For example, a binding for the identity
  function can be called with an `Int` and with a `Text`.
- A `mut` binding is not generalized. It keeps one monomorphic type that may widen when
  reassigned with a subtype of a union, but it cannot be used at unrelated types.
- A named `fn` or `let` lambda follows the same let-generalization rules. A named function
  is recursive inside its own body.
- Applications unify the callee's type with the argument types and a fresh result type.
  Union-typed parameters accept any member through expected-type checking.
- `if` branches join their result types. If branches produce different types, the join is
  an anonymous union: `if hot { "fire" } else { 7 }` has type `Text | Int`. Without an
  `else`, the missing branch contributes `()`.
- `while` and `for` produce `()`. Loop conditions must be `Bool`; `break` and `continue`
  contribute `Never` inside loops and are rejected outside loops.
- Pattern matching narrows the subject in each arm. Closed subjects are checked for
  exhaustiveness and unreachable arms; open subjects keep runtime handling.
- `is` tests refine types in `if` branches. The true branch narrows to the tested member
  and the false branch removes it. Narrowing is lexical and flow-sensitive; reassigning a
  narrowed `mut` binding widens it back to its declared type.
- `panic(...)` has type `Never`, the bottom type, so it fits any expected result type.
  Expressions that always diverge — such as `return`, `break`, `continue`, and `panic` —
  do not constrain the surrounding branch type.
- Numeric arithmetic unifies `Int` and `Float` by promoting `Int` to `Float`. Boolean
  operators and conditions stay strict.

Occurs checks prevent infinite types such as `a = a -> Int`. Unification also powers
generic declaration instantiation and trait-bound checking, described in the next chapter.

## Equality, ordering, and operations

Different types have different capabilities:

- `==` and `!=` work on values of the same type. Structural equality applies to tuples,
  structs, enums, declared unions, and text; numeric equality promotes `Int` and `Float`;
  functions and `ref T` cells compare by identity.
- `<`, `<=`, `>`, `>=` work on numbers, `Text` in lexicographic order, and values of the
  same enum type in ordinal order.
- Arithmetic works on `Int` and `Float`, with promotion in mixed expressions.
- `+` concatenates when either operand is `Text` and renders the other operand.
- `in`, `|`, `&`, and `-` operate on bitsets of matching domains; bitset rules are in
  [Bitsets](bitsets.md).

Using an unsupported operation is a located type error when the checker can see the
types.

## Static versus dynamic boundaries

Most Rasta code is statically typed. Foreign interoperability introduces dynamic values
when the class is not known from a literal `javaClass("...")` call, and reflection
metadata is a regular structural record. Those dynamic edges stay documented and keep
runtime checks in place. Inside Rasta code, inferred types, annotations, unions, traits,
and interfaces give the checker enough information to report mistakes before execution.

## What the checker does not cover

The checker verifies the core language, modules, generics, traits, interfaces, patterns,
bitsets, errors, loops, and references. Some runtime checks remain for cases that depend
on values:

- Division or modulo by zero and integer overflow panic at runtime.
- `succ` at the last enum variant and `pred` at the first panic at runtime.
- Open pattern matches can reach the runtime fallback and panic with
  `match: no arm matched`.
- Foreign calls enforce overloads and conversions at the bridge.

These panics represent defects or boundary conditions and stay separate from recoverable
`Err` values.

## Summary

- Rasta checks types before execution with Hindley–Milner inference and optional
  annotations.
- `let` bindings generalize, `mut` bindings stay monomorphic, and branches join into
  anonymous unions.
- Unions narrow with `is`, patterns narrow with arm bindings, and closed pattern matches
  are checked for exhaustiveness.
- There is no inheritance; polymorphism comes from generic trait bounds, interfaces, and
  unions.

Next, [Generics, traits, and interfaces](generics-traits-interfaces.md) explains how to
abstract over types and behavior.
