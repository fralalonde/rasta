# Traits and interfaces

Two contracts. One static, one dynamic. **No inheritance anywhere.**

## Plain `trait` — generic contracts

A trait names methods a type can satisfy. Generic code bounded by traits is statically
checked and specialized per concrete type conceptually; the bootstrap evaluator checks
bounds and dispatches through a per-program trait table.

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

let p = Point { x: 1, y: 2 };
print(render(p));
print(render(7));
```

- `trait Name { ... }` declares a contract. The first parameter of every method is
  untyped `self`; every other parameter and the return type carry explicit annotations.
  At least one method is required; method names are unique within a trait.
- A method may be required (`fn show(self) -> Text;`) or have a default body
  (`fn label(self) -> Text { "value" }`).
- `give Trait for Type { ... }` implements the contract for a non-generic named type
  (struct, enum, declared union, or builtin such as `Int`, `Float`, `Bool`, `Text`).
  Each trait method without a default is mandatory. Method signatures must match the
  trait signature; implementation bodies are checked against the trait return type.
- One `give` per (trait, type) pair, and one method name per target type across traits.
  Duplicate gives, missing methods, extra methods, signature mismatches, and ambiguous
  method names are located errors. Coherence across modules follows with the module
  system; `give` target syntax is contextual (`for` stays an ordinary identifier).
- Bounds: `fn f<T: Show + Measure>(x: T)` declares rigid function type parameters with
  trait constraints. Parameters without bounds are ordinary inference variables.
  Trait parameters cannot repeat, use builtin type names, or name an interface.
  Inside the body a bound parameter exposes only its trait methods (`x.show()`).
- Trait bound satisfaction is checked at every call boundary. Calling `render(1)`
  requires `give Show for Int`; otherwise the located diagnostic reports
  `type Int does not implement trait Show`. Explicit type parameters are rigid while
  checking the body, so `fn bad<T>(x: T) -> T { 1 }` reports `expected T, got Int`.
- Trait methods are called with postfix syntax (`value.show()`), works on concrete
  implementations (`p.show()`) and generic bounds, and takes precedence over free
  functions used as postfix method sugar while fields, variants, and native methods win.
- Plain traits are contracts, not value types: `let x: Show` is rejected with a hint to
  use `<T: Show>` or an interface.
- Runtime dispatch uses a per-program table keyed by concrete runtime type and method
  name. Bytecode lowering later specializes directly per concrete type.

## `interface` — dynamic dispatch contracts

An interface is a named method set usable as a value type. Values coerce at expected
interface boundaries; dispatch is dynamic through the method table.

```rasta
interface Display {
    fn display(self) -> Text;
}

struct Point { x: Int, y: Int }

give Display for Point {
    fn display(self) -> Text { "Point" }
}

fn shout(x: Display) -> Text {
    x.display() + "!"
}

let p = Point { x: 1, y: 2 };
print(shout(p));
```

- `interface Name { ... }` declares a bodyless method set. As with traits, the first
  parameter is untyped `self` and other parameters/returns are explicitly typed.
  Default method bodies belong to traits; interfaces reject them with a hint.
- `give Interface for Type { ... }` implements every interface method for a non-generic
  named type. The same signature, missing/extra method, duplicate, and ambiguity checks
  apply. A type may implement several interfaces and traits with distinct method names.
- Implementations coerce to the interface at expected boundaries: `let`, annotations,
  function arguments/results, struct fields, and union members (`Display | ()`).
  A non-implementing type is rejected with `expected Display, got Point`.
- Interface values expose only their interface methods (`x.display()`). Unknown methods
  report `interface Display has no method .missing`. Interfaces cannot be used as trait
  bounds; pass them as value types directly.
- Interfaces do not extend interfaces and there is no inheritance tree.
- `is` tests interface implementation (`d is Display` is `true`), and `Display | ()`
  narrows with `is ()`.
- Bootstrap representation: an interface value keeps the implementing value and
  dispatches through the same per-program type/method registry; equality and printing
  see the underlying value. A future bytecode backend can materialize explicit fat
  handles without changing source semantics.

## Choosing — blunt table

| Need | Use |
|---|---|
| Static abstraction, hot path, generics | `trait` bound → specialized dispatch |
| Heterogeneous values behind one behavior | `interface` handle → dynamic dispatch |
| One of a closed set of unrelated types | anonymous union `A` or `B` + `is` |
| Named finite cases, ordered, no payload | `enum` |
| Data with named fields | `struct` |

No `extends` for any of them. Behavior is given, not inherited.

## Status

Live in bootstrap v0: `trait` and `interface` declarations, bodyless and default trait
methods, `give` implementations, generic function type parameters with multi-trait bounds,
rigid-body checking, satisfaction diagnostics, interface coercions, interface value
unions/narrowing, and runtime dispatch for non-generic target types from
`TypeChecker`-checked programs (`rasta`, `jah run`, `jah check`, LSP diagnostics). Generic
`give` targets, module coherence/orphan rules, and bytecode monomorphization/fat pointers
remain future work.
