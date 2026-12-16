# Hindley-Milner

Full Hindley-Milner inference. Because why not. No type annotations needed. Ever required.
Spec first. Bootstrap v0 checks types at runtime; the checker is milestone #1.

## Types

```text
Type   ::= Int | Float | Bool | Text | Nada | Clot
         | Type "->" Type            // wuk, curried conceptually, arity checked
         | "(" Type ")" | tvar
Scheme ::= forall a1 ... an. Type
```

- `Int` = 64-bit, `Float` = 64-bit. Mixed arithmetic promotes `Int` to `Float` (special numeric rule).
- `Nada` is one value, not zero values. No `void` hole, no null.
- `Clot` is the error value.
- Planned: `Maybe[T]`, `List[T]`, `Map[K,V]`, records/`valahala` types, `ref T`.

## Algorithm

Standard Damas-Milner, algorithm W (or J):

- `fi x = e;` → infer `e`, **generalize** free type vars not in env → `forall`. Let-polymorphism.
- `vary x = e;` → infer, **no generalization** (mutable binding stays monomorphic).
- `wuk f(a, b) { body }` → fresh type vars for params, infer body, unify with result;
  generalize at binding site. Recursive name in scope as monomorphic during inference,
  generalized after.
- Lambda `wuk(x) { body }` → `tvar -> tvar`, not generalized until bound with `fi`/`wuk`.
- Application `f(a)` → unify `type(f)` with `type(a) -> fresh`.
- `if c { a } else { b }` → `c : Bool`; unify branch types; result is unified type.
  Missing `else`: unify branch type with `Nada`.
- Blocks: infer each statement; value = last. Declarations contribute no useful value (`Nada`).
- `return e` / `bleed e`: bottom (`forall a. a`) for control-flow escaping; function returns
  from the enclosing `wuk`. `bleed` reason is `Text` (or any rendered value? spec: Text first).
- Unification: occurs check (`a ~ a -> Int` fails), path compression, generalize only
  free vars not in env. No subtyping outside numeric promotion.

## Builtin schemes

```text
print : forall a. a -> Nada
len   : Text -> Int
+     : Int -> Int -> Int
        Float -> Float -> Float
        Int -> Float -> Float
        Float -> Int -> Float
        Text -> forall a. a -> Text    // renders other side (bootstrap rule)
- * / % : Int -> Int -> Int | float variants with promotion
< <= > >= : Int -> Int -> Bool | Float ... | Text -> Text -> Bool
== != : forall a. a -> a -> Bool    // numeric promotion allowed
!     : Bool -> Bool
&& || : Bool -> Bool -> Bool        // short-circuit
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

- [x] Spec (this doc)
- [ ] Collect constraints / infer
- [ ] Unify + generalize + occurs check
- [ ] Builtin schemes + numeric promotion rules
- [ ] `clot`/`bleed` effects (simple: `bleed` reason Text, effects later)
- [ ] `rastac check` runs HM, not just parser
- [ ] Optional annotations checked against inferred type (never required)
- [ ] JVM bytecode emits erased types

Bootstrap runtime still catches type errors as Clots. That is the safety net until W lands.
