# Functions and closures

Functions are values in Rasta. They can be named, passed to other functions, returned,
stored in structs and tuples, and called with postfix method syntax. This chapter covers
function definitions, closures, recursion, blocks, and method notation.

## Named functions

Declare a named function with `fn`:

```rasta
fn add(a, b) {
    a + b
}

fn main() {
    print(add(20, 22));   // 42
}
```

A function body is a block. The last expression in the block is the function's result, so
`add` returns `a + b` without a `return` keyword. `return` is available for early exits:

```rasta
fn abs(x) {
    if x < 0 { return -x; }
    x
}

print(abs(-7));   // 7
```

An empty body, or a body whose final statement produces nothing, returns `()`.

Named functions can be recursive:

```rasta
fn fact(n) {
    if n <= 1 { 1 } else { n * fact(n - 1) }
}

print(fact(6));   // 720
```

A top-level `fn main()` is invoked automatically after top-level statements when it takes
zero arguments. Other functions can be called from top-level statements or from `main`.

## Parameters and annotations

Function parameters are names. Type annotations are optional because Rasta infers
function types with Hindley–Milner inference:

```rasta
fn square(x) { x * x }

fn describe(name: Text, count: Int) -> Text {
    name + ": " + count
}
```

When annotations are present, calls are checked against them. Without annotations, the
inferred principal type constrains calls just as strongly. For example, `square("x")` is
reported by the type checker because `square` inferred `Int -> Int`.

An arity mismatch or a type mismatch is a static error where types are known; the
checker reports the function or argument and the expected and actual types.

## Lambdas and first-class functions

An unnamed function is written with `fn` and a parameter list:

```rasta
let square = fn(x) { x * x };
print(square(9));   // 81
```

Functions are first-class values. They can be stored in bindings, placed in tuples and
structs, passed as arguments, and returned from other functions:

```rasta
fn applyTwice(f, x) {
    f(f(x))
}

let inc = fn(n) { n + 1 };
print(applyTwice(inc, 5));   // 7
```

A function type is written with `->` between argument and result types. For example,
`Int -> Int` describes a function from `Int` to `Int`, and a two-argument function has
type `Int -> Int -> Int` in curried notation. The type checker infers these types and
checks higher-order calls.

## Closures

A lambda or nested `fn` captures the bindings of the surrounding scope. Captured
bindings stay live after the outer function returns, so closures can hold private state:

```rasta
fn makeCounter() {
    mut count = 0;
    fn() {
        count = count + 1;
        count
    }
}

let counter = makeCounter();
print(counter());   // 1
print(counter());   // 2
```

The captured `mut count` belongs to the closure, so each call updates the same binding.
Closures created in the same scope share captured mutable bindings; a separate call to
`makeCounter` creates a fresh binding.

Explicit `ref T` cells also work across closures and give you an explicit handle to share
mutability:

```rasta
let total = ref 0;
let addToTotal = fn(value) {
    total.set(total.get() + value);
};
addToTotal(5);
addToTotal(7);
print(total.get());   // 12
```

Use ordinary captured `mut` for single-task closure state and `ref T` cells when a handle
needs to be passed explicitly or shared across `dread` spawns.

## Blocks and scopes

A `{ ... }` block opens a new lexical scope. Its value is the value of its last statement,
or `()` when the block is empty. Blocks appear as function bodies, `if` branches, and loop
bodies. Bindings created inside a block are visible in nested blocks and go out of scope
when the block ends, unless they are captured by a closure:

```rasta
fn main() {
    let overall = 32;
    let value = if true {
        let extra = 10;
        overall + extra
    } else {
        0
    };
    print(value);   // 42
}
```

A free-standing `{ ... }` is not an expression literal in bootstrap v0; attach the block
to a function, branch, loop, or spawn. The branch above shows how local bindings stay
scoped to the branch while producing its value.

## Named functions are bindings

A named `fn` is an immutable binding for a function value in the current scope. Like
`let`, function names can shadow outer bindings. The binding is visible inside its own
body for recursion:

```rasta
fn greet(name) { "hello " + name }

fn main() {
    fn greet() { "hi" }
    print(greet());
}
```

## Postfix method notation

Any function can be called in postfix form. Writing `receiver.f(args)` passes `receiver`
as the first argument to `f`:

```rasta
fn increment(n) { n + 1 }

fn kind(shape) { shape.discriminant() }

union Shape { Point, Circle(Float) }

fn main() {
    print(20.increment());              // 21
    print(Shape.Circle(1.5).kind());    // Shape.Tag.Circle
}
```

Resolution works from left to right:

- `x.name` first looks up a field or member named `name` on `x`. Struct fields,
  enum/union members, native methods such as `Text.length`, and builtin methods resolve
  this way.
- If no member is found, `x.f(args)` calls a function named `f` with `x` prepended to the
  argument list.

This lets ordinary functions read as methods without a separate method-definition syntax:

```rasta
fn bump(n) { n + 1 }
let count = 7;
print(count.bump());            // 8
print("love".len());            // 4
print((1, 2).len());            // 2
```

Methods are first-class values too. A member function can be bound and called later; the
method chapter in the [language reference](https://github.com/fralalonde/rasta/blob/main/doc/language.md#postfix-methods)
notes the exact resolution rules.

## Functions and the type checker

The type checker gives functions principal types with let-polymorphism. A function bound
with `let` (or declared with top-level `fn`) can be used at multiple types when its
definition is polymorphic:

```rasta
let identity = fn(x) { x };

print(identity(42));       // 42
print(identity("love"));   // love
```

A `mut` binding is not generalized: it keeps one monomorphic type for its lifetime.
Explicit generic functions with trait bounds (`fn render<T: Show>(x: T)`) are covered in
[Generics, traits, and interfaces](generics-traits-interfaces.md).

## Summary

- `fn` defines named functions, nested functions, and lambdas; the last expression is the
  result, and `return` exits early.
- Functions are first-class values with inferred types `T -> U -> R`.
- Closures capture surrounding bindings, including live `mut` bindings; `ref T` cells
  provide explicit shared mutable handles.
- Postfix notation `receiver.f(args)` calls a function with the receiver as its first
  argument after field and member lookup.

Next, control flow shows how `if`, `while`, `for`, and blocks compose these values.
