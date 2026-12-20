# Control flow and loops

Rasta control flow is expression-oriented. `if` produces a value, `match` produces a
value, and loops evaluate to `()`. This chapter covers conditionals, `while`, `for`,
`break`, and `continue`.

## `if` expressions

An `if` expression chooses between two branches:

```rasta
fn grade(score) {
    if score >= 90 { "irie" }
    else if score >= 70 { "good" }
    else { "keep going" }
}

print(grade(85));   // good
print(grade(95));   // irie
```

The condition must have type `Bool`. Rasta has no truthiness: numbers and text are not
conditions. When both branches are present, each branch is checked and their result types
are joined. For example, a `Text` branch and an `Int` branch produce `Text | Int`:

```rasta
fn kind(n) {
    if n == 0 { "zero" } else { n }
}

print(kind(0));   // zero
print(kind(42));  // 42
```

The result has type `Int | Text`, which can later be narrowed with `is` or `match`.

Without an `else`, a false condition produces `()`:

```rasta
let note = if false { "shown" };
print(note);      // ()
```

`if` are expressions and are commonly used on the right-hand side of a binding, as the
return expression of a function, or as an argument to another call.

## `while` loops

`while condition { body }` repeats while the condition is `Bool` true:

```rasta
mut i = 0;
mut sum = 0;
while i < 5 {
    sum = sum + i;
    i = i + 1;
}
print(sum);   // 10
```

`while` evaluates to `()`. Bindings declared inside the body are scoped to the body on
each iteration.

## `for` loops

`for name in iterable { body }` runs the body once for each item. The loop variable is
immutable and scoped to the loop body:

```rasta
for value in (3, 5, 7) {
    print(value);
}
```

Iterating over a tuple walks its elements directly. Mixed tuple elements join into one
union element type, so `for value in (1, "two", true)` binds `value` with type
`Int | Text | Bool`, which you can narrow with `is` or `match` inside the body.

Custom iterables use a trait or interface method named `next` with the signature
`next(self) -> T | ()`. Each call produces the next `T`; returning `()` ends the loop:

```rasta
trait Countdown {
    fn next(self) -> Int | ();
}

struct Counter { state: ref Int, limit: Int }

give Countdown for Counter {
    fn next(self) -> Int | () {
        let current = self.state.get();
        if current >= self.limit {
            ()
        } else {
            self.state.set(current + 1);
            current
        }
    }
}

fn total<T: Countdown>(iter: T) -> Int {
    mut sum = 0;
    for value in iter {
        sum = sum + value;
    }
    sum
}

fn main() {
    let counter = Counter { state: ref 0, limit: 4 };
    print(total(counter));   // 0 + 1 + 2 + 3 = 6
}
```

The static checker resolves `for` over tuples directly, over bitsets in ordinal order, and
over other types through a zero-extra-parameter `next(self) -> T | ()` method. Invalid
`next` signatures, non-iterables, and unknown parameter types are reported before
execution; annotate a parameter when its iterable type is needed for checking.

## `break` and `continue`

Inside a `while` or `for` loop:

- `break;` exits the innermost loop immediately.
- `continue;` starts the next iteration of the innermost loop immediately.

```rasta
mut i = 0;
mut oddSum = 0;
while i < 10 {
    i = i + 1;
    if i % 2 == 0 { continue; }
    if i > 7 { break; }
    oddSum = oddSum + i;
}
print(oddSum);   // 1 + 3 + 5 + 7 = 16

mut seen = 0;
for item in (3, 5, 7, 9) {
    if item == 5 { continue; }
    if item == 9 { break; }
    seen = seen + item;
}
print(seen);     // 3 + 7 = 10
```

Loop control is valid only inside a loop. Functions, lambdas, trait and interface methods,
and `dread` spawn blocks begin a new loop depth, so `break` or `continue` inside a nested
function cannot affect an outer loop and is reported as `break outside loop` or
`continue outside loop`.

## `return` and loops

`return` exits the enclosing function, including from inside a loop:

```rasta
fn firstGreater(xs: (Int, Int, Int, Int), limit: Int) {
    for x in xs {
        if x > limit { return x; }
    }
    ()
}

print(firstGreater((1, 4, 9, 16), 5));   // 9
```

`while`, `for`, and `if` without `else` all produce `()` where no value is supplied. Loop
bodies are ordinary blocks, so a block ending in an expression still discards the loop
value; `for` and `while` themselves always evaluate to `()`.

## Summary

- `if` is an expression whose branches are joined; a missing `else` contributes `()`.
- `while` repeats while its `Bool` condition holds.
- `for` iterates tuples, bitsets, and values implementing `next(self) -> T | ()`; its loop
  variable is immutable and loop-scoped.
- `break` and `continue` affect the innermost loop only.

Next, composite types shows how data is grouped into tuples, structs, enums, and unions.
