# Errors and panics

Rasta has two distinct failure paths. Expected, recoverable failures are values carried
in `Err<E>` inside a union. Defects and unchecked host failures call `panic`, which
unwinds to the current thread or dread's default panic handler.

## Errors as values

`Err(value)` constructs an error payload wrapper. Its payload is available at `.value`.
A fallible function states the result as a union:

```rasta
fn parseFlag(text: Text) -> Bool | Err<Text> {
    if text == "on" { true }
    else if text == "off" { false }
    else { Err("expected on or off") }
}

let ok = parseFlag("on");
let bad = parseFlag("maybe");
print(ok);      // true
match bad {
    Err(reason) => print("error: " + reason),
    value => print(value),
}
```

`Err<E>` is an ordinary value: store it, return it, pass it, print it, and match it.
Expected failures belong in `Err` signatures. Examples include parsing, lookup,
validation, and IO wrappers.

`Err` values can be matched with `Err(reason)` or `Err` and combined with guards and
nested patterns. Exhaustive checking treats `Err<E>` as a closed one-constructor shape, so
a `Bool | Err<Text>` match needs `true`, `false`, and `Err(...)` arms. A plain wildcard or
binding arm covers the success side when the success type is open, such as `Int`.

## Propagating errors with `try`

`try expr` unwraps the success side of an error union and returns an `Err` early from the
enclosing function:

```rasta
fn parse(s: Text) -> Int | Err<Text> {
    if s == "ok" { 7 } else { Err("bad input") }
}

fn twice(s: Text) -> Int | Err<Text> {
    let value = try parse(s);
    value * 2
}

match twice("ok") {
    Err(reason) => print("err " + reason),
    value => print(value),          // 14
}
```

- `try expr` accepts an expression whose type is `T | Err<E...>` (or a union with several
  error alternatives). It produces the success type `T`.
- When the runtime value is an `Err`, `try` returns that `Err` from the enclosing named
  `fn` or lambda without panicking.
- In an annotated function, the function's declared return type must accept the propagated
  error alternatives. Otherwise the diagnostic points at the `try` with expected and
  actual error types.
- In an unannotated function, propagation contributes the error union to the inferred
  return type.
- A union with several success members keeps them: `A | B | Err<E>` unwraps to `A | B`.
  A bare `Err<E>` unwraps to `Never`.
- `try` outside a function or applied to a type without an `Err` alternative is rejected
  statically.

## Unwrapping with `!`

Postfix `!` unwraps the success side of an error union and panics if the value is `Err`:

```rasta
fn parse(s: Text) -> Int | Err<Text> {
    if s == "ok" { 7 } else { Err("bad input") }
}

print(parse("ok")!);      // 7
// parse("bad")!          // panics with "bad input"
```

The type checker removes every `| Err<...>` alternative from the expression's union type.
`T | Err<E1 | E2>` becomes `T`; `A | B | Err<E>` becomes `A | B`; a bare `Err<E>`
becomes `Never` and always panics when evaluated. At runtime, a success value passes
through unchanged, while an `Err` value becomes a panic carrying its payload. If the
payload is a Java exception, the panic uses its message.

`!` is intended for cases where a failure represents a broken invariant or where a
program is willing to terminate. Prefer `try`, `match`, or the standard library helpers
when the failure is part of normal control flow.

## Catching Java runtime failures with `?`

Foreign Java methods declare checked exceptions in their signatures. The bridge catches
those checked exceptions and returns them as `Err` values automatically. Unchecked
`RuntimeException`s panic by default. Appending `?` to a foreign call catches a
`RuntimeException` and returns it as `Err` instead:

```rasta
let good = javaClass("java.lang.Integer").parseInt("42")!;
print(good);   // 42

let bad = javaClass("java.lang.Integer").parseInt("nope")?;
match bad {
    Err(error) => print(error.getMessage()),
    value => print(value),
}
```

`?` adds `RuntimeException` to the call's error union. If the method already returns
`T | Err<Checked>`, the result becomes `T | Err<Checked | RuntimeException>`.
`?` catches runtime exceptions only; Java `Error`s and fatal VM failures always panic.
`?` composes with `!` and `try`: `foo()?` widens the error union, `foo()?!` panics on any
error after catching runtime exceptions, and `try foo()?` catches runtime failures and
propagates the combined error union.

The type checker reflects literal `javaClass("fully.qualified.Name")` handles at check
time, resolving overloads, return types, and checked exception alternatives. Handles
built from non-literal names stay `Dynamic` across the bridge.

## Panics

`panic("reason")` signals a defect. It does not appear in a function's union types and is
not catchable by Rasta code; its type is `Never`, so it fits any expected result type.

```rasta
fn divide(a, b) {
    if b == 0 { panic("divide by zero"); }
    a / b
}

print(divide(10, 2));   // 5
```

Panics unwind to the current thread or dread's default panic handler. The CLI prints
`panic: reason` followed by source-located call frames and exits with status 1. Panic is
used for broken invariants, impossible states, and unchecked host throwables. Runtime
guards that panic include division or modulo by zero, `succ` past the last enum variant,
`pred` before the first, invalid tuple or struct access, wrong arity or type in dynamic
paths, unbound names, and unmatched runtime pattern fallbacks.

Each panic carries structured runtime information:

- the original `reason`,
- the panic-site `location` and source information,
- innermost-first `frames` with function name, source location, and captured locals.

Frame locals include user bindings and parameters visible at the panic site. Embedders
and tools can inspect this information through the runtime exception's interop members or
the `RastaPanic` API.

## Java exceptions and null

Java failures map cleanly onto the two Rasta failure paths:

| Java behavior | Rasta result |
|---|---|
| Checked exception declared in `throws` | `Err(foreignException)` in the call's union; use `match`/`try`/`!` |
| `RuntimeException` | Panics by default; `?` turns it into `Err<RuntimeException>` |
| `Error` and fatal JVM throwables | Panics |
| `null` | Maps to `()` at the boundary |

The Java bridge catches throwables at the call site so Java exceptions never unwind
across the Rasta boundary. See [Java interop](java-interop.md) for conversions and
checked-exception rules.

## Choosing between `Err` and `panic`

| Situation | Tool |
|---|---|
| Bad input from a user or file | `Err<E>` in the return union |
| Expected lookup failure or missing value | `Err` or `T | ()` |
| Validation or parse failure | `Err<E>` |
| Broken invariant, impossible branch | `panic` |
| Division by zero, invalid access | Panic |
| Java checked exception | `Err<E>` automatically |
| Java runtime exception in normal flow | `?` to capture as `Err<RuntimeException>` |

Every function signature stays honest: panics are documented defects, while recoverable
failures appear in the union type and are checked for coverage.

## Summary

- `Err<E>` carries expected failures as ordinary union values.
- `try` propagates errors from enclosing functions, `!` unwraps or panics, and `?` captures
  Java `RuntimeException`s as values.
- `panic` unwinds defects with structured stack and local information.
- Checked Java exceptions become `Err`; unchecked runtime failures panic unless `?` is
  used.

Next, [Modules](modules.md) explains how files, imports, and visibility organize larger
programs.
