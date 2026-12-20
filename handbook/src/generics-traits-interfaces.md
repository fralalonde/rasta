# Generics, traits, and interfaces

Rasta uses generics for data types and statically checked contracts, traits for
type-parameterized behavior, and interfaces for dynamically dispatched values. None of
these mechanisms use inheritance.

## Generic declarations

`struct` and `union` declarations may take type parameters after the type name:

```rasta
union Option<T> {
    Some(T),
    None,
}

struct Box<T> {
    value: T,
}

union List<T> {
    Nil,
    Cons(T, List<T>),
}
```

- Type parameters are written with angle brackets: `Option<T>`, `Box<T>`, `List<T>`.
- Annotations pass type arguments: `Option<Int>`, `Box<(Int, Text)>`, `List<Text>`.
  The checker verifies that the number of arguments matches the declaration.
- Constructors, struct literals, field access, and pattern bindings instantiate the
  parameters and infer arguments from values, annotations, and surrounding types.
- Parameters are rigid placeholders inside the declaration template and are erased at
  runtime. Runtime values keep their variant and nominal shape.
- Recursive declarations write their type arguments explicitly, as in
  `Cons(T, List<T>)`.

```rasta
union Option<T> {
    Some(T),
    None,
}

struct Box<T> {
    value: T,
}

union List<T> {
    Nil,
    Cons(T, List<T>),
}

fn unwrapOr(option: Option<Int>, fallback: Int) -> Int {
    match option {
        Option.Some(value) => value,
        Option.None => fallback,
    }
}

fn sum(xs: List<Int>) -> Int {
    match xs {
        List.Nil => 0,
        List.Cons(head, tail) => head + sum(tail),
    }
}

fn main() {
    let boxed = Box { value: 21 };
    print(boxed.value + boxed.value);   // 42

    let values = List.Cons(1, List.Cons(2, List.Cons(3, List.Nil)));
    print(sum(values));                // 6
    print(unwrapOr(Option.Some(9), 0)); // 9
    print(unwrapOr(Option.None, 42));  // 42
}
```

Generic `enum` declarations are not part of bootstrap v0; enums hold no payloads. Use a
generic `union` when variants carry data.

## Traits

A `trait` declares a statically checked contract. Traits support required methods,
default method bodies, and generic bounds:

```rasta
trait Show {
    fn show(self) -> Text;
    fn label(self) -> Text { "value" }
}

struct Point { x: Int, y: Int }

give Show for Point {
    fn show(self) -> Text {
        "(" + self.x + ", " + self.y + ")"
    }
}

give Show for Int {
    fn show(self) -> Text { "int " + self }
}

fn render<T: Show>(value: T) -> Text {
    value.label() + ": " + value.show()
}

fn main() {
    let p = Point { x: 1, y: 2 };
    print(render(p));    // value: (1, 2)
    print(render(7));    // value: int 7
}
```

- `trait Name { ... }` declares methods with an untyped `self` first parameter. Every
  other parameter and every return type carries an annotation. A trait needs at least one
  method, and method names are unique within it.
- Required methods end with `;`. Default methods have a body that implementations inherit.
- `give Trait for Type { ... }` supplies the implementation for a non-generic named type,
  such as a struct, enum, declared union, or builtin like `Int`, `Float`, `Bool`, or
  `Text`. Every required method must be present, signatures must match, and extra methods
  are rejected.
- Generic functions declare bounded type parameters with `fn name<T: Trait + Other>(...)`.
  The bound makes the trait's methods available on values of type `T` and requires an
  implementation at each call boundary. A missing implementation is reported as
  `type Type does not implement trait Trait`.
- Inside a generic body, parameters are rigid. The checker verifies that the body works
  for every type satisfying the bounds, rather than silently specializing to one concrete
  type.
- Traits are contracts, not value types. `let x: Show` is rejected; use a generic bound
  such as `fn f<T: Show>(x: T)` or an interface when values of different types need to sit
  behind one type.

Trait methods are called with postfix syntax: `value.show()`. The method name takes
precedence over a free function of the same name used as postfix sugar.

## Interfaces

An `interface` declares a dynamic dispatch contract usable as a value type:

```rasta
interface Display {
    fn display(self) -> Text;
}

struct Point { x: Int, y: Int }

give Display for Point {
    fn display(self) -> Text { "Point" }
}

fn shout(value: Display) -> Text {
    value.display() + "!"
}

fn main() {
    let p = Point { x: 1, y: 2 };
    print(shout(p));     // Point!
    print(p is Display); // true
}
```

- `interface Name { ... }` contains bodyless method declarations. The first parameter is
  an untyped `self` and remaining parameters and returns are annotated. Default method
  bodies belong to traits and are rejected in interfaces.
- `give Interface for Type { ... }` implements every interface method for a non-generic
  named type, with the same signature, duplicate, and ambiguity checks as traits.
- Values of implementing types coerce to the interface at expected boundaries: annotated
  bindings and parameters, function results, struct fields, and union members. A type
  without an implementation is reported as a mismatch such as
  `expected Display, got Point`.
- Interface values expose only the interface's methods. Calling an unknown method is a
  located error. Interfaces do not extend other interfaces.
- `value is Interface` tests whether a value's type implements the interface. An
  interface value can participate in an anonymous union such as `Display | ()` and narrow
  with `is`.
- Interfaces cannot be used as trait bounds; they are value types instead.

Both traits and interfaces are implemented with a per-program type and method registry in
the bootstrap runtime. A future bytecode backend can specialize trait-bounded generic
calls and represent interface values with explicit handles without changing source
semantics.

## Choosing a contract

| Need | Use |
|---|---|
| Static abstraction, generic algorithms, zero-cost specialization later | `trait` bound: `fn f<T: Show>` |
| Heterogeneous values behind one behavior at runtime | `interface` value: `fn f(x: Display)` |
| One of a closed set of unrelated types | anonymous union `A | B` with `is` or `match` |
| Named finite cases without payloads | `enum` |
| Named finite cases with payloads | `union` |
| Named data fields | `struct` |

## Current limits

Bootstrap v0 supports `give` for non-generic named target types. Generic `give` targets,
orphan/coherence rules for distributed libraries, and bytecode monomorphization or fat
interface handles are future work. Trait and interface declarations, bounds, default
methods, runtime dispatch, and module-qualified identities work today.

## Summary

- Generic `struct` and `union` declarations take type parameters, infer arguments at
  constructors and patterns, and erase parameters at runtime.
- Traits provide statically checked methods and default bodies; generic functions use
  `T: Trait` bounds checked at call sites.
- Interfaces provide dynamic dispatch value types with expected-boundary coercion.
- Rasta composes behavior with generics, traits, interfaces, and unions rather than
  inheritance.

Next, [Errors and panics](errors-and-panics.md) shows how failures travel through your
types and across boundaries.
