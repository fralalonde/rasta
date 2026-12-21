# Hindley-Milner

Full Hindley-Milner inference. Annotations stay optional. The checker runs before
evaluation in `rasta`, `jah run`, `jah check`, `jah eval`, `jah test`, and LSP diagnostics,
so statically knowable mistakes become located compile errors with expected/got types.

## Types

```text
Type   ::= Int | Float | Bool | Text | ()
         | Err<E>                      // error wrapper
         | EnumName | UnionName[<Type, ...>] | StructName[<Type, ...>]
         | (Type, ...) | StructName { f: Type, ... }
         | A | B                       // anonymous union, inline
         | bitset of Enum | bitset of 0..N  // fixed-domain bitset
         | ref Type                    // explicit reference
         | Type "->" Type              // fn
         | "forall" a1 ... an. Type    // scheme
```

- `Int` = 64-bit, `Float` = 64-bit. Mixed arithmetic promotes `Int` to `Float`.
- `()` is the unit type and value. `T | ()` is the present-optional union; absence is `()`.
- `Err<E>` wraps expected failures. `panic` returns `Never`/bottom and unwinds to the
  thread/dread default handler. Foreign calls map checked exceptions into `Err<E1 | E2>`;
  RuntimeException is absent unless the call uses `?`, which adds it to the error union.
  See [errors.md](errors.md).
- Enums nominal (closed ordered scalar variants, no payloads, no inheritance).
- Declared `union Name { Variant(T...), ... }` introduces a nominal closed tagged sum:
  each unit variant has type `Name`; each payload variant is a constructor
  `T1 -> ... -> Tn -> Name`; declaration order gives ordinal. Its companion ordered enum is
  `Name.Tag`, and `discriminant : Name -> Name.Tag` maps a value to the active tag.
- Structs nominal closed field sets (no inheritance); tuples structural positional.
- Generic `struct`/`union` declarations carry rigid parameter placeholders in their
  field/payload templates (`union Option<T> { Some(T), None }`, `struct Box<T> { value: T }`).
  An annotation `Box<Int>` or `Option<Text>` resolves to a `Named` type with arguments;
  arity must match the declaration. Constructors, struct literals, field projections, and
  pattern payloads substitute parameters with fresh inference variables (or the concrete
  arguments from the subject/annotation), so applications infer and check like generic
  functions. Runtime erases arguments and keeps nominal tags.
- Unions anonymous structural sums; rules in [unions.md](unions.md).
- Traits bound generic parameters (`fn render<T: Show + Measure>(value: T)`) and are
  statically checked; interfaces are explicit dynamic value types coerced from implementing
  types at expected boundaries. See [traits.md](traits.md). No inheritance hierarchy
  outside `A <: A | B`, interface implementation coercion, and Int→Float numeric promotion.

## Algorithm

Standard Damas-Milner, algorithm W (or J), with union join and trait constraints:

- `let x = e;` → infer `e`, **generalize** free type vars not in env → `forall`. Let-polymorphism.
- `mut x = e;` → infer, **no generalization** (mutable binding stays monomorphic).
- `fn f(a, b) { body }` → fresh type vars for params, infer body, unify with result;
  generalize at binding site. Recursive name in scope as monomorphic during inference,
  generalized after.
- `fn f<T: Show + Measure>(x: T) -> Text { ... }` → explicit type parameters become rigid
  inference variables with trait constraints while checking the body; `T` appears in
  annotations and trait-method projections (`x.show()`). At calls, instantiated variables
  carry the constraints and binding to a concrete type checks `give Trait for Type`.
  Unconstrained annotations in the body cannot specialize rigid parameters (`fn bad<T>(x: T) -> T { 1 }`
  reports `expected T, got Int`).
- Lambda `fn(x) { body }` → `tvar -> tvar`, not generalized until bound with `let`/`fn`.
- Application `f(a)` → unify `type(f)` with `type(a) -> fresh`; a union-typed parameter
  accepts any member via subtyping/expected-type check.
- `if c { a } else { b }` → `c : Bool`; no-else unifies branch with `()`.
  Branch results join: `join(A, B) = A | B` (flattened, deduped) when they differ.
- `while cond { body }` checks `cond : Bool` and the body for effect; result is `()`.
  `break` and `continue` yield `Never` inside a loop and report `break outside loop` /
  `continue outside loop` otherwise. Loop depth resets across functions, lambdas,
  trait/interface methods, and `dread` spawns.
- `for name in iterable { body }` binds an immutable, loop-scoped `name`. Tuple iterables
  join all item types into one element type. Other iterables resolve a trait or interface
  method `next(self) -> T | ()`: zero parameters besides `self`; the result union must
  contain `()` and at least one value member, and the element type is the union of those
  value members. Generic iterable parameters resolve `next` through their trait bounds.
  Non-iterables and malformed `next` signatures report `for cannot iterate ...`,
  `iterator next wants 0 params besides self, got ...`, or
  `iterator next must return T | (), got ...`. Loop result is `()`.
- Blocks: infer each statement; value = last. Declarations contribute `()`.
- `enum` declaration introduces nominal type `Name` and fixed bindings for each variant
  (`Name.Variant : Name`); `ord : Name -> Int`; `succ`/`pred : Name -> Name`.
- `struct` declaration introduces nominal constructor `Name { f: T, ... } -> Name` and
  field projections `Name.f : Name -> T`. Literal checks exact fields. Generic struct
  literals instantiate parameters with fresh vars and infer the result arguments from
  field values and expected types.
- `union` declaration templates substitute type parameters per constructor use and per
  matched subject; missing payload/arity errors use the instantiated declaration.
- Generic declaration instantiation is shallow for inference: fresh vars live in argument
  positions of `Named` types, participate in unification/generalization/occurs checks, and
  are replaced when annotated or constrained by values.
- Tuple literal `(e1, ..., en)` → `(T1, ..., Tn)`; `.i` projection requires literal index < n.
  `()` is the unit value, not a zero-tuple.
- `return expr` gives `()` in statement position; `return` participates in function return type.
- `panic : Text -> Never`; bottom unifies with every expected type. No exception effect.
- Postfix `expr!` removes every `| Err<...>` member from `expr`'s union type: `T | Err<E>`
  becomes `T`; `A | B | Err<E>` becomes `A | B`; bare `Err<E>` becomes `Never`. At runtime a
  success value passes through and an `Err` payload panics (foreign Exception payloads panic too).
- `try expr` requires an error union (`T | Err<E...>`), returns the success type `T`, and
  contributes `Err<E...>` to the enclosing function's return type. Annotated returns must
  accept that error union; unannotated functions infer the joined union. A bare `Err<E>`
  gives `Never`. Propagation uses an internal control-flow signal caught at the function
  root; `try` outside a function or with an expression lacking `Err` is a static error.
- Foreign call `expr?` widens the call's error union with `RuntimeException`: base `T` becomes
  `T | Err<RuntimeException>`, and `T | Err<E...>` becomes `T | Err<E... | RuntimeException>`.
  Checked exceptions from Java `throws` clauses already enter `Err<...>` without `?`.
- Pattern matching: each arm pattern narrows the subject type in its arm scope; lowercase
  bindings take the narrowed type; union/struct/tuple patterns destructure nominal and
  product members; guards must be `Bool`. Exhaustiveness/reachability checking uses the
  closed enum/union variant sets and literal/tuple/struct shapes.
- Bitsets: `bitset of Enum` resolves a closed enum domain (including companion union tag
  enums) to its variant ordinal range; `bitset of min..max` resolves a non-negative
  literal range with width 1..4096. `bitset` operators `|`, `&`, `-` require two bitsets of
  the same domain and return that domain; `in` requires an element matching the domain
  (`Enum` for enum domains, `Int` for ranges) and `Bool`; equality works on same-domain
  bitsets. `[elements]` with an expected/annotated bitset type checks each element; enum
  literals without an annotation infer their shared enum domain; numeric and empty
  literals require an expected type. `for` iterates enum bitsets as enum values and range
  bitsets as `Int`. Domain mismatches and bad ranges are located errors.
- Modules: the module loader validates explicit `use` imports and `pub` visibility before
  checking, then modules are checked in dependency order with shared type/trait/give
  tables keyed by module-qualified names. Imported public functions and constants inject
  their generalized schemes; imported structs/unions/enums inject type bindings meta
  types; imported traits/interfaces map trait bounds and dynamic dispatch to the same
  qualified identity. Private declarations in separate modules stay distinct. The root
  module keeps unqualified names, preserving single-file diagnostics and behavior.
- References: `ref expr` has type `ref T` where `T` is `expr`'s inferred type.
  `cell.get() : T` and `cell.set(v) : ()` require `v : T`; `ref T` is invariant across
  checkSubtype/unification so a cell's element type cannot widen. `.get`/`.set` are
  native ref methods and unknown members report `ref has no field .x`. Explicit cells
  share identity through closures/dread snapshots; ordinary `mut` bindings keep snapshot
  semantics and closure capture stays live/shared within a thread.
- Reflection: `reflect : forall a. a -> Reflection`; reflection metadata fields are typed
  Text, Int, and tuples of Text/Int. Compile-time reflection for compiler plugins shares
  this metadata schema over checked declarations and types.
- Java FFI: `javaClass : Text -> JavaClass`; literal class names reflect into specific
  class/object types, `.new` and method calls resolve overloads statically (with runtime
  enforcement), declared checked exceptions join `Err<E1 | E2>`, unchecked
  RuntimeExceptions panic unless `?` adds `Err<RuntimeException>`, and Java null crosses as
  `()`. Non-literal or unknown classes stay `Dynamic` across the bridge.
- `?` canonicalizes error unions by merging all `Err` alternatives into one payload union:
  applying `?` to `T | Err<E>` gives `T | Err<E | RuntimeException>`; applying it to plain
  `T` gives `T | Err<RuntimeException>`. `!` and `try` consume or strip these `Err`
  alternatives consistently.
- Union narrowing `is`: in `if x is T` then-branch narrow to `T`, else branch subtract `T`
  from `x`'s union. Flow-sensitive, lexical. Rules in [unions.md](unions.md).
- Trait bounds: `f<T: Show>` adds constraint `T: Show`; resolved at instantiation and at
  every call boundary; missing `give Show for Type` reports `type Type does not implement
  trait Show`. Bound method access resolves through the declaration's trait signatures,
  with ambiguity diagnostics for duplicate method names across bounds. Primary trait
  signatures (not polymorphic values) drive method types.
- Trait/interface implementations: `give Trait for Type` registers non-generic named target
  implementations. Duplicate gives, missing/extra methods, signature mismatches, and
  duplicate method names per target are rejected before execution. Trait declarations check
  default method bodies with a rigid `Self` constrained by the trait.
- Interface types: `Display` is a nominal value type; expected-interface checking accepts
  an actual type when a `give Display for Actual` exists, including as union members;
  method access uses the interface's bodyless method set. Runtime dispatch uses the
  per-program registry keyed by concrete runtime type and method name.
- Unification: occurs check (`a ~ a -> Int` fails), path compression, generalize only
  free vars not in env. No subtyping outside union member widening and numeric promotion.

## Builtin schemes

```text
print : forall a. a -> ()
len   : Text -> Int  |  (a, b, ...) -> Int
ord   : forall E:Enum. E -> Int
succ  : forall E:Enum. E -> E        // partial: panic at last
pred  : forall E:Enum. E -> E        // partial: panic at first
panic : Text -> Never
Err   : forall a. a -> Err<a>
discriminant : forall U:Union. U -> U.Tag
+     : Int|Int->Int, Float|Float->Float, Int|Float->Float, Float|Int->Float,
        Text -> forall a. a -> Text    // renders other side (bootstrap rule)
- * / % : numeric variants with Int->Float promotion
< <= > >= : Int->Int->Bool | Float variants | Text->Text->Bool | E:Enum -> E -> Bool
== != : forall a. a -> a -> Bool      // numeric Int/Float promotion allowed; enums same type
!     : Bool -> Bool                    // prefix negation; postfix ! unwraps a union result
&& || : Bool -> Bool -> Bool          // short-circuit
```

Java interop schemes follow [errors.md](errors.md): declared checked exceptions become
`| Err<...>`; `?` adds `RuntimeException` to that union.

## Errors

Blunt diagnostics. Unify mismatch shows both types and the source span.
Example:

```rasta
fn add1(x) { x + 1 }
add1("no")      // error: file.rasta:2:6: argument 1 of add1: expected Int, got Text
```

Rejected before run. No runtime surprise for this class of bug. Diagnostics include
source location, expected and actual type, and the operation/argument/field context.
The checker reports the first error and stops.

FFI and reflection values remain `Dynamic` across the bridge so host methods and dynamic
reflection stay usable; core math, calls, fields, patterns, annotations, and composites
are checked statically.

## Status

- [x] Spec (this doc + types/unions/enums/traits/errors)
- [x] Collect constraints / infer
- [x] Unify + generalize + occurs check
- [x] Builtin schemes + numeric promotion rules
- [x] Enum/struct/tuple nominal/structural checking
- [x] Anonymous union join/subtyping + `is` narrowing
- [x] Generic type declarations (`struct`/`union` type parameters), template
  substitution, arity checks, inferred constructor/field/pattern instantiation, and
  instantiated coverage
- [x] Trait/interface declarations, `give` implementations, default trait bodies, generic
  function type parameters and multi-trait bounds, rigid-body checking, interface value
  coercion, and runtime dispatch/`is` checks
- [ ] Generic `give` targets, orphan rules, bytecode monomorphization, and explicit
  fat interface handles
- [x] Declared `union` declarations, payload constructors, companion tag enums, `discriminant`
- [x] Postfix `!` unwrap type removal and runtime behavior
- [x] Runtime Java FFI bridge, `?`/`!` call behavior, reflection metadata, pattern matching
- [x] Pattern typing, payload destructuring, duplicate/arity checks, per-arm narrowing
- [x] Pattern exhaustiveness / unreachable-arm checking for closed subjects (`Bool`,
  `()`, enums, declared unions, structs, tuples, `Err`); open matches keep runtime
  fallback
- [x] Static foreign call error unions for known literal `javaClass(...)` handles and
  checked-exception method signatures; unknown/dynamic handles keep `Dynamic`
- [x] `try` propagation with inferred or annotated error unions and function-root runtime
  propagation
- [x] Exhaustive `Err` coverage and payload narrowing diagnostics
- [x] `jah check` and direct `rasta` execution run the checker, not just the parser
- [x] Optional `let`/`mut`, parameter, return, struct, union, and function annotations
- [x] Explicit `ref T` cells (`ref expr`, `.get()`, `.set()`), invariant reference typing,
  identity equality, and documented closure/dread sharing rules
- [x] Loop control and iteration checking: `while`/`for` result typing, immutable scoped loop
  bindings, `break`/`continue` loop-depth validation and boundary resets, tuple element joins,
  and iterator `next(self) -> T | ()` protocol/bound diagnostics
- [x] Module-graph checking: explicit imports, `pub` visibility, duplicate/missing/private/
  cycle diagnostics, cross-module functions/constants/types/traits/interfaces/gives, and
  single-file compatibility
- [x] Bitset typing and enum bridging: enum/range domains, inferred enum literals,
  expected-type literal checking, `in`/bitwise ops, iteration elements, and domain errors
- [x] Standard library v0 module checking across bundled `std` resources and `jah test`
- [ ] JVM bytecode emits erased types

Bootstrap runtime panics remain the safety net for open pattern matches, edge cases
such as `succ` at the last variant, and arithmetic divide-by-zero.
