# Rasta talk

Blunt tour. Everything here runs in bootstrap v0 unless marked **design**.

## File

`*.rasta`. `//` line comment, `/* ... */` block comment. Semicolons optional; use them, be clear.

```sh
bin/rasta examples/hello.rasta
bin/rasta check examples/hello.rasta
bin/jah run examples/hello.rasta
bin/rastac check examples/hello.rasta
```

`rasta` is the primary interpreter command; see [rasta.md](rasta.md).

## Unit and absence

The unit value is `()`. A block or fn with nothing to say returns `()`. A missing `else`
branch gives `()`. `()` is a real value with its own type; every value is present.
Failure lives in `Err`, never in a null hole.

## Bindings

```rasta
let x = 10;          // immutable. assign = panic until checked statically.
mut y = 20;          // movable. y = 21; fine.
let x = x + 1;       // shadowing. RHS sees old x.
```

- `let` = immutable binding. `mut` = movable binding.
- Reassignment searches enclosing scopes.
- `let`/`mut` always creates in the current scope (shadows).
- Init runs before the new name exists: `let x = x + 1;` sees old `x`.

## References

Explicit mutable cells use `ref T`:

```rasta
fn bump(counter: ref Int) {
    counter.set(counter.get() + 1);
}

let counter = ref 0;
let inc = fn() { counter.set(counter.get() + 1); };
inc();
bump(counter);
print(counter.get());    // 2

mut current = ref 10;
current.set(current.get() + 1);
current = ref 99;        // requires mut binding to replace the cell
print(current.get());    // 99
```

- `ref expr` copies the current value into a fresh cell of type `ref T`.
- `.get()` reads the cell; `.set(value)` replaces its contents and returns `()`.
- Cell contents stay mutable even through a `let` binding. Binding reassignment still
  requires `mut`.
- Cells are shared by handle across calls and closures. `let alias = cell` aliases the
  same cell; `ref cell` creates a new cell holding the old reference.
- `ref T` is invariant: `ref Int` does not fit `ref Int | Text`. Use `ref (Int | Text)`
  for a reference to a union value, or `ref Int | Text` for a union that may hold a
  reference or text.
- Dread snapshots copy `mut` bindings, while explicit reference cells are shared across
  spawns. `RastaRef` get/set are thread-safe; for compound updates across tasks use
  `atomic()` or a channel handshake.
- Reference values compare by identity with `==`/`!=`; `cell is ref T` tests runtime type.

## Postfix methods

Methods use postfix notation: `receiver.method(args)`. Any function or builtin is callable
this way with the receiver as its first argument:

```rasta
fn kind(shape) { shape.discriminant() }
print(Shape.Circle(1.5).kind());     // bound to fn kind(shape)
print("love".len());                 // 4
print(Low.succ());                   // Tide.Slack
print(javaClass("java.lang.StringBuilder").new("x").toString());
```

- `x.f(args)` resolves a field first, then a function named `f` with `x` prepended.
- Methods stay first-class: `let m = shape.discriminant; m()`.
- Struct fields and `.length` still use plain field access (`p.x`, `"love".length`).

## Values

| Type | Literal | Notes |
|---|---|---|
| `Int` | `42`, `-7` | 64-bit (`Long`) |
| `Float` | `3.14` | 64-bit (`Double`); Int promotes in mixed math |
| `Bool` | `true`, `false` | strict. No truthy numbers. |
| `Text` | `"one\nlove"` | escapes: `\n \t \r \" \\` |
| `()` | `()` | unit value |
| `Fn` | `fn(x) { x }` | first-class function |
| `Err` | `Err(value)` | error payload wrapper, `.value` |
| Enum | `Tide.Slack` | named, closed, ordered values |
| Tuple | `(1, "a", true)` | immutable, `.0`, `.1`, ... |
| Struct | `Point { x: 1, y: 2 }` | named fields, no inheritance |

Types overview: [types.md](types.md). Enum details: [enums.md](enums.md). Unions: [unions.md](unions.md).

## Operators

High → low precedence:

1. unary: `!x`, `-x`
2. `* / %`
3. `+ -`
4. `< <= > >=` (numbers, Text lexicographic, same-type enums by ordinal)
5. `== !=` (numeric compare across Int/Float; values structurally; enums same type only)
6. `&&`
7. `||`

- `&&`, `||` short-circuit and demand `Bool`.
- `/` by zero = panic. `%` by zero = panic.
- `Text + anything` = concatenation, other side rendered (`"x=" + 10` → `x=10`).
- Postfix `!` unwraps a union result: `value!` removes `Err` alternatives from its type and
  panics if the runtime value is `Err`. `Err("reason")!` panics with `reason`.
- Everything else strict. `1 + true` = panic at runtime (static error with HM).

## Fn (functions)

```rasta
fn add(a, b) {
    a + b            // last expression = value
}

fn abs(x) {
    if x < 0 { return 0 - x; }
    x;
}

let sq = fn(x) { x * x };   // lambda. first-class fn.
```

- Named `fn` is an immutable binding, closure over its env. Recursion works.
- Lambda captures live env. Captured `mut` stays live.
- Arity mismatch = panic in bootstrap (static error later).
- Wrong arg types = panic at runtime in bootstrap (static error later).
- Top level runs in order. Then, if a zero-arg `fn main()` exists, it runs.
- `return` returns early. No return = last expression of body.

## Blocks and scope

`{ ... }` opens a scope. Value = last statement. Empty block = `()`.
Bodies of `if`, `fn`, `spawn` are blocks.

## If

`if` is an expression. Branch must be `Bool`.

```rasta
let sign = if n < 0 { "neg" } else if n == 0 { "zero" } else { "pos" };
```

Without `else` and condition false → `()`.

## Loops

`while condition { body }` repeats while the condition is `Bool` true. `for name in iterable {
body }` binds an immutable loop variable and runs the body once per item. Both loops evaluate
to `()`. `return` inside the body returns from the enclosing `fn`.

```rasta
mut i = 0;
mut sum = 0;
while i < 5 {
    sum = sum + i;
    i = i + 1;
}
print(sum);   // 10

for value in (3, 5, 7) {
    if value == 5 { continue; }
    print(value);
}
```

- `break` leaves the innermost loop; `continue` starts its next iteration. Loop control
  resolves against the enclosing loop only. Functions, lambdas, trait/interface methods, and
  `dread` spawns start a fresh loop scope, where control reports `break outside loop` or
  `continue outside loop`.
- `for` over a tuple yields one joined element type. A mixed tuple such as
  `(1, "two", true)` yields `Int | Text | Bool`, which narrows with `is` or `match`.
- Other iterables use the iterator protocol: a trait or interface method
  `next(self) -> T | ()` with zero extra parameters. Each call yields the next `T`; `()`
  ends the loop. Generic code can require the contract with a trait bound:
  `fn total<T: Countdown>(iter: T) -> Int { ... }`. See
  [traits.md](traits.md).
- The loop variable is immutable and scoped to the loop body. `for` and `in` are contextual
  identifiers, so functions and bindings may still use those names.
- Static diagnostics reject non-iterables, `next` methods with extra parameters or invalid
  return shapes, loop-variable reassignment, and loop control outside a loop.

## Bitsets

`bitset of Tide` or `bitset of 0..63` is a fixed-domain ordinal set backed by a compact
word mask. Literals use square brackets; enum domains infer from enum elements, while
range literals and empty literals take an expected type or annotation.

```rasta
enum Tide { Low, Slack, High }

let rough: bitset of Tide = [Low, High];
let active: bitset of 0..63 = [1, 3, 63];

print(High in rough);       // true
print(rough | [Slack]);     // [Tide.Low, Tide.Slack, Tide.High]
print(rough & [High]);      // [Tide.High]
print(rough - [Low]);       // [Tide.High]
print(active - [1]);        // [3, 63]
for tide in rough { print(tide); }
```

- Domains are either a closed enum (including companion union tag enums such as
  `Shape.Tag`) or a non-negative literal range `min..max` with width `1..4096`.
- Operators: `in` membership, `|` union, `&` intersection, `-` difference, `==`/`!=`.
  Mixing domains is a static error.
- A literal like `[Low, Slack]` infers its enum domain; `[1, 2]` and `[]` need an
  expected bitset type (annotation, parameter, or matching operand).
- `for` iterates set bits in ordinal order: enum variants for enum domains and `Int`
  values for ranges.
- Display renders enum bitsets with variant names and range bitsets with integers.
- Text carries native methods: `.length`, `.trim()`, `.upper()`, `.lower()`,
  `.contains(part)`, `.startsWith(prefix)`, `.endsWith(suffix)`, `.replace(from, to)`,
  `.substring(start, end)`, `.indexOf(part)`, and `.repeat(count)`.

## Modules

Each `.rasta` file is a module. Single-file programs keep top-level execution and `main`.
Multi-file programs import explicit public items:

```rasta
// src/math/vector.rasta
pub struct Vec { x: Int, y: Int }

pub fn add(a: Vec, b: Vec) -> Vec {
    Vec { x: a.x + b.x, y: a.y + b.y }
}

// src/main.rasta
use math.vector.{ Vec, add };
use std.math.square;

fn main() {
    let v = add(Vec { x: 1, y: 2 }, Vec { x: 3, y: 4 });
    print(v.x + v.y);
    print(square(5));
}
```

- Module paths use dots relative to the entry file's directory (`src/math/vector.rasta`
  is `math.vector`). `std` resolves from the bundled standard-library tree.
- Declarations are private by default. Prefix `pub` exposes a top-level `fn`, `let`/`mut`,
  `enum`, `struct`, `union`, `trait`, `interface`, or `give` declaration to importers.
- `use module.path.item;` imports one item; `use module.path.{a, b};` imports a list.
  `use` and `pub` are top-level declarations. Wildcard imports, aliases, and re-exports
  wait for a later pass.
- Non-root library modules contain declarations only (`fn`, constants, types, traits,
  interfaces, `give`). Top-level executable statements report
  `library module ... permits declarations only`.
- Dependencies initialize before importers. Imported bindings share the dependency's slot
  and identity. Import cycles report `import cycle: ...`; missing or private items report
  located visibility errors.
- Module types and traits carry qualified runtime identities, so private declarations in
  separate modules stay separate. See [modules.md](modules.md).
- The bundled standard library modules (`std.core`, `std.math`, `std.collections`,
  `std.text`, `std.io`, `std.fs`, `std.os`, `std.time`, `std.sync`, `std.test`) are
  imported the same way. See [stdlib.md](stdlib.md).

## Errors

Errors are ordinary values. `Err(value)` wraps expected failures; `panic("reason")`
unwinds defects to the current thread/dread's default panic handler.

```rasta
fn divide(a, b) {
    if b == 0 { panic("divide by zero"); }
    a / b
}

let failed = Err("too hot");
print(failed.value);     // too hot
let good = if true { 7 } else { Err("no") };
print(good!);            // 7; Err! panics with its payload
```

Foreign Java methods with checked exceptions return `T | Err<E1 | E2>`. RuntimeExceptions
panic by default; a foreign call with `?` suffix catches RuntimeExceptions as `Err`,
`!` unwraps the success side and panics on any `Err` payload, and `try expr` early-returns
an `Err` value from the enclosing function while unwrapping the success type. Full model:
[errors.md](errors.md).

## Pattern matching

`match subject { pattern [if guard] => result, ... }` is an expression:

```rasta
union Shape { Point, Circle(Float), Rect(Float, Float) }

fn describe(shape) {
    match shape {
        Shape.Point => "point",
        Shape.Circle(r) if r > 10.0 => "big circle",
        Shape.Circle(r) => "circle " + r,
        Shape.Rect(w, h) => "rect " + (w * h),
        _ => "other",
    }
}

match Err("no") {
    Err(reason) => reason,
    ok => ok,
}
```

Patterns: `_`, lowercase bindings, literals, uppercase constants, `Enum.Variant`,
`Union.Variant(payloads)`, `Err(p)`, tuples, and `Type { field, other: p }` struct patterns.
Arms try top to bottom; no match panics. Full table: [patterns.md](patterns.md).

## Reflection

`value.reflect()` returns a metadata record (also `typeName.reflect()`):

```rasta
struct Point { x: Int, y: Int }
let r = Point { x: 1, y: 2 }.reflect();
print(r.kind);          // struct
print(r.name);          // Point
print(r.field_names);   // (x, y)
print(r.field_types);   // (Int, Int)
```

Fields: `kind`, `name`, `arity`, `field_count`, `field_names`, `field_types`,
`variant_count`, `variant_names`, `variant_arities`, `variant_types`. Runtime now; the same
model is designed for compile-time reflection in compiler plugins. Full details:
[reflection.md](reflection.md).

## Java FFI

```rasta
let sb = javaClass("java.lang.StringBuilder").new("one");
sb.append(" love");
print(sb.toString());

let parsed = javaClass("java.lang.Integer").parseInt("42")!;
let bad = javaClass("java.lang.Integer").parseInt("nope")?;
match bad { Err(e) => print(e.getMessage()), ok => print(ok) }
```

- `javaClass("...")` returns a class handle; `.new(args...)` constructs, static methods and
  fields use dot access; instances use postfix methods and field access.
- Checked Java exceptions arrive as `Err(foreignException)` and are included in static
  error unions for known `javaClass("...")` handles. RuntimeExceptions panic by default;
  append `?` to the foreign call to catch them as `Err`.
- `!` unwraps success values and panics on any `Err` payload, including Java exceptions;
  `try expr` propagates `Err` values from the enclosing function instead.
- Java null maps to `()` and `()` passes as null to reference parameters.
- Details and conversion table: [ffi.md](ffi.md). Exception rules: [errors.md](errors.md).
- Rust libraries load through `rustLibrary("path-or-crate")` and the stable C ABI v1. Calls
  return values or `Err(payload)`, Rust panics become Rasta panics, and opaque handles
  expose `.release()` after explicit ownership transfer. `Jahfile` `native { rust "..." }`
  builds crates during `jah build`. See [rust-ffi.md](rust-ffi.md).

## Dreads (structured concurrency)

```rasta
dread {
    spawn { job("lookout"); }
    spawn { job("helm"); }
}
print("all joined");
```

All `spawn` blocks run on virtual threads. `dread` waits for all before leaving.
A panic in any child is delivered to the caller after siblings finish. Only `spawn { }`
allowed inside `dread`. Native `channel()` mailboxes pass values between tasks; `atomic(n)`
provides an integer counter shared across tasks. See [dreads.md](dreads.md).

## Enums

```rasta
enum Tide { Low, Slack, High }

let t = Slack;
print(t);            // Tide.Slack
print(Tide.High);    // qualified works too
print(ord(t));       // 1
print(succ(t));      // Tide.High
print(pred(High));   // Tide.Slack
print(Low < Slack);  // true
```

Closed, ordered, first-class values. `ord`, `succ`, `pred`. `< <= > >=` compare ordinal
inside one enum type; mixing enum types is a panic. No payloads, no inheritance.
See [enums.md](enums.md).

## Declared unions

`union` declares a nominal tagged union with payload variants:

```rasta
union Shape {
    Point,
    Circle(Float),
    Rect(Float, Float),
}

let p = Shape.Point;           // unit variant value
let c = Shape.Circle(1.5);     // constructor call
print(c);                      // Shape.Circle(1.5)
print(discriminant(c));        // Shape.Tag.Circle
print(ord(discriminant(c)));   // 1
print(discriminant(c) == Shape.Tag.Circle); // true
```

- Variants live under the union name. Unit variants are values; payload variants are
  constructor functions taking their arity.
- Every union has a companion tag enum `Name.Tag` with variant names and ordinals.
  `discriminant(value)` converts a union value to that tag enum (a normal ordered enum).
- Constructor arity mistakes, unknown variants, and `discriminant` on non-unions panic.
- Payloads are immutable; equality and display include type, variant, and payload.
  See [unions.md](unions.md).

## Tuples

```rasta
let pair = (1, "love");
print(pair.0);          // 1
print(pair.1);          // love
print(len(pair));       // 2
let nested = ((1, 2), (3, 4));
print(nested.1.1);      // 4
print((1 + 2, "x"));    // (3, x)
let one = (42,);        // singleton tuple
```

Immutable, structural equality. Access `.0`, `.1`, ...; chained `.1.1` works. Parenthesize
for grouping normally: `(1 + 2) * 3`. Empty `()` is the unit value.

## Structs

```rasta
struct Point { x: Int, y: Int }

let p = Point { x: 1, y: 2 };
print(p.x + p.y);      // 3
print(p);              // Point { x: 1, y: 2 }
print(p == Point { x: 1, y: 2 });   // true
```

- Nominal. Fields declared with names and types; literal requires every field exactly once.
- Fields read-only in v0; reassign the whole `mut` binding for a new value.
- Missing/unknown field = panic. Non-struct literal = panic.
- No methods, no inheritance. Behavior comes from traits/interfaces ([traits.md](traits.md)).
- Field types may be tuples or unions: `struct Vec { a: Int | Text, b: (Int, Text) }`.

## Builtins

| Builtin | Type (spec) | Does |
|---|---|---|
| `readln()` | `() -> Text \| ()` | reads one stdin line, unit at end |
| `getenv(name)` | `Text -> Text \| ()` | environment variable or unit |
| `writeRaw(text)` | `a -> ()` | writes rendered text to stdout without newline |
| `writeErr(text)` | `a -> ()` | writes rendered text to stderr without newline |
| `writeErrLine(text)` | `a -> ()` | writes rendered text + newline to stderr |
| `print(x)` | `a -> ()` | writes rendered `x` + newline, returns `()` |
| `len(x)` | `Text -> Int` or `(a, b, ...) -> Int` | Text or Tuple length |
| `ord(e)` | `Enum -> Int` | enum ordinal, 0-based |
| `succ(e)` | `E -> E` | next enum variant; panic at last |
| `pred(e)` | `E -> E` | previous enum variant; panic at first |
| `panic(msg)` | `Text -> Never` | unwind to thread/dread default panic handler |
| `Err(value)` | `a -> Err<a>` | construct error payload value |
| `discriminant(u)` | `Union -> Union.Tag` | active variant as companion tag enum |
| `reflect(v)` | `a -> Reflection` | runtime reflection metadata (postfix `v.reflect()`) |
| `channel()` | `() -> Channel` | native unbounded blocking mailbox with `put`/`send` and `take`/`recv` |
| `atomic(initial)` | `Int -> Atomic` | native integer counter with `get`, `incrementAndGet`, `addAndGet` |
| `javaClass(name)` | `Text -> JavaClass` | Java class handle for FFI |
| `rustLibrary(path)` | `Text -> RustLibrary` | load a Rust cdylib or crate directory over ABI v1 |

## Reserved words

`is` outside expressions stays reserved with doc pointers. `ref`, `trait`, `interface`,
and `give` are live declarations: see [traits.md](traits.md), [types.md](types.md), and
[unions.md](unions.md). Rust FFI boundary types, handles, and build rules live in
[rust-ffi.md](rust-ffi.md).

## Missing in v0 (blunt)

Destructuring beyond match patterns and bytecode generation are still ahead. The HM type
checker is live for annotations, unions/`is`, patterns, generics, traits/interfaces,
error flow, loops, modules, and bitsets; Java FFI, `?`, postfix `!`, reflection, pattern
matching, and the standard library v0 modules are live. See [stdlib.md](stdlib.md).
