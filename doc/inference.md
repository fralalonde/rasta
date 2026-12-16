# Hindley-Milner

Full Hindley-Milner inference. Because why not. No type annotations needed. Ever required.
Spec first. Bootstrap v0 checks types at runtime; the checker is milestone #1.

## Types

```text
Type   ::= Int | Float | Bool | Text | Nada | Clot
         | EnumName | StructName | (Type, ...) | StructName { f: Type, ... }
         | A | B                       // anonymous union, inline
         | ref Type                    // explicit reference
         | Type "->" Type              // wuk
         | "forall" a1 ... an. Type    // scheme
```

- `Int` = 64-bit, `Float` = 64-bit. Mixed arithmetic promotes `Int` to `Float` (numeric rule).
- `Nada` is one value. No null. `T | Nada` is the no-null optional.
- `Clot` is the error value. `bleed` has bottom result; reason is `Text`.
- Enums nominal (closed ordered variants, no payloads, no inheritance).
- Structs nominal closed field sets (no inheritance); tuples structural positional.
- Unions anonymous structural sums; rules in [unions.md](unions.md).
- Traits bound generic parameters and are monomorphized; interfaces are explicit dynamic
  handle types. See [traits.md](traits.md). No subtyping hierarchy outside `A <: A | B`
  and Int→Float numeric promotion.

## Algorithm

Standard Damas-Milner, algorithm W (or J), with union join and trait constraints:

- `fix x = e;` → infer `e`, **generalize** free type vars not in env → `forall`. Let-polymorphism.
- `vary x = e;` → infer, **no generalization** (mutable binding stays monomorphic).
- `wuk f(a, b) { body }` → fresh type vars for params, infer body, unify with result;
  generalize at binding site. Recursive name in scope as monomorphic during inference,
  generalized after.
- Lambda `wuk(x) { body }` → `tvar -> tvar`, not generalized until bound with `fix`/`wuk`.
- Application `f(a)` → unify `type(f)` with `type(a) -> fresh`; a union-typed parameter
  accepts any member via subtyping/expected-type check.
- `if c { a } else { b }` → `c : Bool`; no-else unifies branch with `Nada`.
  Branch results join: `join(A, B) = A | B` (flattened, deduped) when they differ.
- Blocks: infer each statement; value = last. Declarations contribute `Nada`.
- `enum` declaration introduces nominal type `Name` and fixed bindings for each variant
  (`Name.Variant : Name`); `ord : Name -> Int`; `succ`/`pred : Name -> Name`.
- `struct` declaration introduces nominal constructor `Name { f: T, ... } -> Name` and
  field projections `Name.f : Name -> T`. Literal checks all fields exact.
- Tuple literal `(e1, ..., en)` → `(T1, ..., Tn)`; `.i` projection requires literal index < n.
- `return e` / `bleed e`: bottom for the escaping branch; `bleed` reason `Text`.
- Union narrowing `is`: in `if x is T` then-branch narrow to `T`, else branch subtract `T`
  from `x`'s union. Flow-sensitive, lexical. Rules in [unions.md](unions.md).
- Trait bounds: `f<T: Show>` adds constraint `T: Show`; resolved at instantiation;
  unspecialized residual bound = error in polymorphic value (monomorphization guarantee).
- Unification: occurs check (`a ~ a -> Int` fails), path compression, generalize only
  free vars not in env. No subtyping outside union member widening and numeric promotion.

## Builtin schemes

```text
print : forall a. a -> Nada
len   : Text -> Int  |  (a, b, ...) -> Int
ord   : forall E:Enum. E -> Int
succ  : forall E:Enum. E -> E        // partial: Clot at last
pred  : forall E:Enum. E -> E        // partial: Clot at first
+     : Int|Int->Int, Float|Float->Float, Int|Float->Float, Float|Int->Float,
        Text -> forall a. a -> Text    // renders other side (bootstrap rule)
- * / % : numeric variants with Int->Float promotion
< <= > >= : Int->Int->Bool | Float variants | Text->Text->Bool | E:Enum -> E -> Bool
== != : forall a. a -> a -> Bool      // numeric Int/Float promotion allowed; enums same type
!     : Bool -> Bool
&& || : Bool -> Bool -> Bool          // short-circuit
```

## Errors

Blunt diagnostics. Unify mismatch shows both types and the source span.
Example:

```rasta
wuk add1(x) { x + 1 }
add1("no")      // error: Text vs Int at `x + 1`
```

Rejected before run. No runtime surprise for this class of bug.
Recoverable: report first error, stop. No cascade novel.

## Status

- [x] Spec (this doc + types/unions/enums/traits)
- [ ] Collect constraints / infer
- [ ] Unify + generalize + occurs check
- [ ] Builtin schemes + numeric promotion rules
- [ ] Enum/struct/tuple nominal/structural checking
- [ ] Anonymous union join/subtyping + `is` narrowing
- [ ] Trait bounds / interface coercion checking
- [ ] `clot`/`bleed` effects (simple: `bleed` reason Text, effects later)
- [ ] `rastac check` runs HM, not just parser
- [ ] Optional annotations checked against inferred type (never required)
- [ ] JVM bytecode emits erased types

Bootstrap runtime still catches type errors as Clots. That is the safety net until W lands.
