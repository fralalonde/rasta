# Traits and interfaces

Two contracts. One static, one dynamic. **No inheritance anywhere.**

## Plain `trait` — monomorphized contract

A trait names methods a type can satisfy. Generic code bounded by a trait is
monomorphized: one specialized body per concrete type. Direct calls. No vtable. No
runtime type metadata. Zero-cost abstraction.

Draft syntax:

```rasta
trait Show {
    wuk show(self) -> Text;
}

struct Point { x: Int, y: Int }

give Show for Point {
    wuk show(self) -> Text {
        "(" + self.x + ", " + self.y + ")"
    }
}

wuk render<T: Show>(value: T) -> Text {
    value.show()
}

fix p = Point { x: 1, y: 2 };
print(render(p));        // specialized render<Point>, direct call
```

- `trait` = contract only; methods may be required (no bodies) or default bodies.
- `give Trait for Type { ... }` implements the contract for a nominal type
  (struct, enum, valahala, builtin where allowed). One `give` per (trait, type) pair.
- Bounds: `wuk f<T: Show + Measure>(x: T)` — conjunction with `+`. No trait inheritance.
- Trait methods dispatch statically on the bound. `T: Show` in a generic context does
  not exist as a runtime value type: you cannot hold "some Show" without choosing
  monomorphization.
- Monomorphization rules: specialize generic wuks per concrete type at static call
  sites; recursive generics terminate at concrete instantiation; trait method calls on
  `self` resolve to the concrete `give`. Coherence: orphan rule — a `give` must be in
  the module owning the trait or the type. Overlap rejected.
- Object safety does not apply; plain traits are not values.
- Coherence/conflict diagnostics: duplicate `give`, missing method, signature mismatch,
  unsatisfied bound.

## `interface` — dynamic dispatch contract

An interface is the runtime-handle form. Values of an interface type carry data + method
table (fat pointer). Dynamic dispatch is explicit in the type; no inheritance tree.

Draft syntax:

```rasta
interface Display {
    wuk display(self) -> Text;
}

give Display for Point {
    wuk display(self) -> Text { "Point" }
}

wuk shout(x: Display) -> Text {
    x.display() + "!"
}
```

- `interface` = named method set, usable as a value type. `x: Display` is a handle.
- `give Interface for Type { ... }` builds the method table for that type. No subtype
  relation: `Point <: Display` is not declared and not inferred; the handle is explicit
  at the call/assignment boundary.
- Coercion: `Point` value → `Display` handle at an expected-interface boundary.
  Explicit in the type, automatic at the edge (no hidden vtable on ordinary structs).
- No null interface handles. Absence = `Point | Nada` / `Display | Nada`.
- Interfaces do not extend interfaces. Need two capabilities? Take two params or a
  tuple `(A, B)` of handles, or declare one interface with the combined method set.
  No diamond inheritance, ever.
- Object-safety rules: interface methods dispatch dynamically; generic methods and
  `self`-by-value returns that mention `Self` are rejected unless specified later as
  trait-only. Method set is closed at declaration.
- Method table shape: array of function pointers + data pointer; calls are indirect;
  no RTTI hierarchy, no `instanceof` tree. `is` on interface unions tests tags/method
  table identity, not supertypes.

## Choosing — blunt table

| Need | Use |
|---|---|
| Static abstraction, hot path, generics | `trait` bound → monomorphized |
| Heterogeneous values behind one behavior | `interface` handle → dynamic dispatch |
| One of a closed set of unrelated types | anonymous union `A` or `B` + `is` |
| Named finite cases, ordered, no payload | `enum` |
| Data with named fields | `struct` / `valahala` |

No `extends` for any of them. Behavior is given, not inherited.

## Status

Design. Bootstrap v0 reserves `trait`, `interface`, `give`; parser points here. Runtime
already has the nominal types to implement them on (structs, enums, builtins). Checker
comes with HM; monomorphization and interface tables land with the bytecode backend.
