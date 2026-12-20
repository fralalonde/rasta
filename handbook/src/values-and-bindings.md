# Values, bindings, and references

This chapter covers the basic building blocks of every Rasta program: source files,
values, bindings, operators, and explicit references.

## Source files

Rasta source files use the `.rasta` extension. A file is one module, and a single-file
program is the trivial single-module case.

- Line comments start with `//` and run to the end of the line.
- Block comments are written `/* ... */`.
- Semicolons separate statements and are optional in many positions. The examples in this
  book use them consistently so statement boundaries stay easy to read.
- Identifiers are case-sensitive. Declarations use `camelCase` for functions and bindings,
  and `Capitalized` names for types and variants.

Top-level statements execute in order. If the file defines a zero-argument `fn main()`,
it runs after the top-level statements.

## Values

Rasta has a small set of built-in value types. Every value is present; absence is
represented by the unit value `()`.

| Type | Example values | Notes |
|---|---|---|
| `Int` | `42`, `-7` | 64-bit signed integer |
| `Float` | `3.14`, `-0.5` | 64-bit floating point |
| `Bool` | `true`, `false` | strict; only `Bool` values satisfy conditions |
| `Text` | `"one\nlove"` | string with escapes `\n`, `\t`, `\r`, `\"`, and `\\` |
| `()` | `()` | unit value and unit type |
| `Fn` | `fn(x) { x }` | first-class function value |
| `Err` | `Err("bad")` | expected error payload wrapper, read with `.value` |
| Enum | `Tide.Slack` | named closed ordered scalar values |
| Tuple | `(1, "a", true)` | immutable positional product |
| Struct | `Point { x: 1, y: 2 }` | nominal closed record |
| Union | `Shape.Circle(1.5)` | nominal tagged sum; anonymous unions also exist |

Composite values and unions have their own chapter. Here we focus on primitive values,
bindings, operators, and references.

## Unit and absence

The unit value is written `()`. It has its own type, also written `()`. It is an ordinary
value that can be bound, passed, returned, stored in a union, and printed.

A block that ends without a value produces `()`. A function whose body has nothing to
return produces `()`. An `if` expression without an `else` branch produces `()` when its
condition is false:

```rasta
let result = if false { 10 };
print(result);   // ()
```

Rasta has no `null` in source. Expected failure travels in `Err<E>`; optional data is
usually modeled with a union such as `T | ()`. Java `null` maps to `()` at the foreign
boundary.

## Bindings

Bindings are introduced with `let` or `mut`:

```rasta
let x = 10;          // immutable binding
mut y = 20;          // movable binding
y = 21;              // allowed
print(x + y);        // 31
```

- `let name = value;` binds `value` immutably. Reassignment is rejected by the type
  checker with a message such as `x is immutable (let); use mut x = ... to allow
  reassignment`.
- `mut name = value;` declares a binding whose value may be reassigned with `name = expr;`.
- `let` and `mut` always create a binding in the current scope. Declaring the same name
  again shadows the outer binding.
- The initializer runs before the new binding exists. `let x = x + 1;` reads the old `x`
  on the right and then binds the new `x`.

Shadowing keeps values explicit while allowing transformations:

```rasta
let count = 1;
let count = count + 2;
print(count);        // 3
```

Reassignment searches enclosing scopes. Mutating a binding inside a closure therefore
updates the captured binding (see [Functions and closures](functions.md)).

## Operators

Rasta's operators, from highest to lowest precedence, are:

1. unary `!x` (logical negation) and `-x` (numeric negation)
2. `*`, `/`, `%`
3. `+`, `-`
4. `<`, `<=`, `>`, `>=`
5. `==`, `!=`
6. `&&`
7. `||`

```rasta
let total = (2 + 3) * 4;
let same = total == 20 && !false;
print(same);         // true
print(total % 7);   // 6
```

- Arithmetic works on `Int` and `Float`. Mixing an `Int` and a `Float` promotes the `Int`
  to `Float` for that operation.
- `/` and `%` on `Int` by zero panic. Integer arithmetic overflow also panics.
- `+` on `Text` concatenates. If either side of `+` is `Text`, the other side is rendered
  and appended: `"answer = " + 42` produces `"answer = 42"`.
- Comparisons `<`, `<=`, `>`, `>=` work on numbers, on `Text` in lexicographic order, and
  on values of the same enum type in ordinal order.
- `==` and `!=` compare values structurally for tuples, structs, enums, unions, and text,
  and numerically across `Int`/`Float`. Functions and reference cells compare by identity.
- `&&` and `||` require `Bool` operands and short-circuit: the right side is evaluated only
  when needed. Other operators are strict.

Postfix `!` and `?` are part of the error model and are described in
[Errors and panics](errors-and-panics.md). Postfix method calls such as
`"love".len()` are described in [Functions and closures](functions.md).

## Optional values and unit

`()` is a real value with its own type. It is not "missing" and it has no special
truthiness. Conditions require `Bool`; `if () { ... }` is a type error. Optional values are
ordinary unions:

```rasta
fn lookup(key) {
    if key == "answer" { 42 } else { () }
}

let found = lookup("answer");
let missing = lookup("other");
print(found);   // 42
print(missing); // ()
```

A `T | ()` value can be narrowed with `is ()` or handled with pattern matching, and the
standard library's `std.core` module provides helpers such as `isPresent` and `unwrapOr`.

## Explicit references

Values are inline by default. Ordinary bindings are not shared mutable state, and `dread`
spawns receive snapshots of lexical bindings. To share a mutable cell explicitly, create
one with `ref expr`:

```rasta
fn bump(counter: ref Int) {
    counter.set(counter.get() + 1);
}

let counter = ref 0;
let inc = fn() { counter.set(counter.get() + 1); };
inc();
bump(counter);
print(counter.get());    // 2
```

The operations are:

- `ref expr` copies the value of `expr` into a fresh cell. The result has type `ref T`,
  where `T` is the type of `expr`.
- `cell.get()` reads the current value.
- `cell.set(value)` replaces the contents and returns `()`.

A `ref T` is a handle. Copying the handle aliases the same cell:

```rasta
let a = ref 10;
let b = a;
b.set(20);
print(a.get());          // 20
```

Binding immutability and cell mutability are separate concepts. With `let cell = ref 0`,
`cell.set(...)` changes the cell contents, while rebinding `cell = ref 5` is rejected.
Declaring `mut cell = ref 0` allows both; `cell = ref 99` replaces the old handle with a
new cell.

References are invariant in their element type. `ref Int` does not widen to
`ref Int | Text`, because writing a `Text` through that widened type would corrupt the
original `Int` cell. Use `ref (Int | Text)` when the cell's contents may be either type,
or `ref Int | Text` when the value itself is a union of a cell and text.

Reference cells are shared across function calls, closures, struct fields, and `dread`
spawns. Reading and writing a cell is thread-safe, while a read-modify-write sequence
across concurrent tasks still needs `atomic()` or a channel handshake to coordinate the
whole sequence. Dread snapshots and explicit cells are covered in
[Structured concurrency with dreads](dreads.md).

```rasta
struct Holder { cell: ref Int }

let holder = Holder { cell: ref 10 };
holder.cell.set(holder.cell.get() * 2);
print(holder.cell.get());   // 20
```

References compare by identity with `==` and `!=`. `value is ref T` tests at runtime
whether a value is a reference of that type.

## Printing

`print(value)` renders a value and writes it followed by a newline to standard output.
It returns `()`. Rendered forms are readable and match the syntax you use to construct
values:

```rasta
print(42);                       // 42
print("love");                   // love
print(());                       // ()
print((1, "a"));                 // (1, a)
print(Err("reason"));            // Err(reason)
```

The builtins `writeRaw`, `writeErr`, and `writeErrLine` write without formatting a full
line. The `std.io` module provides `println`, `printRaw`, and `eprintln` wrappers.

## Summary

- `let` introduces an immutable binding; `mut` allows reassignment; both shadow in the
  current scope.
- `()` is the ordinary unit value and the result of quiet blocks and missing branches.
- Operators are strict, except for short-circuit `&&` and `||`; `+` on `Text` concatenates
  and renders the other operand.
- `ref T` cells provide explicit shared mutable handles with `.get()` and `.set(value)`.

Next, learn how to define and compose computations with
[functions and closures](functions.md).
