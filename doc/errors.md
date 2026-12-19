# Errors

Rasta has no exception syntax. Failures travel in two forms:

- **`Err<E>`** — an expected, recoverable error carried as an ordinary value in a union.
- **`panic`** — a defect or unchecked host throwable. It unwinds to the current
  thread/dread's default handler and is not a value.

## `Err<E>`

`Err<E>` is the built-in generic error wrapper. Its payload sits in `.value`.
Unions carry success or failure:

```rasta
// A function or foreign call that can fail recoverably
T | Err<E1 | E2>
```

`Err` values are constructed with `Err(value)`. Narrowing uses anonymous-union rules and
`is` ([unions.md](unions.md)): the success member is `T`; the failure member is `Err`.
For a payload union `E1 | E2`, narrow the payload further with `is`.

`Err` values are normal data: store them, return them, pass them, print them. Rasta code
handles them with `if x is Err { ... x.value ... }` or by returning a wider union to the
caller. The bootstrap runtime already provides `Err(value)` and `.value`. The static
HM checker enforces the union types.

Expected failures belong in `Err` signatures. Examples: parsing, lookup, fallible
conversion, validation, IO exposed by safe wrappers. Stdlib functions offer fallible
forms (`checkedDiv -> Int | Err<DivByZero>`, `get -> T | ()`) alongside total/panicking
operators.

## Propagate with `try`

`try expr` unwraps the success side of an error union and early-returns any `Err` value
from the enclosing function:

```rasta
fn parse(s: Text) -> Int | Err<Text> {
    if s == "ok" { 7 } else { Err("bad input") }
}

fn twice(s: Text) -> Int | Err<Text> {
    let value = try parse(s);     // value: Int; Err<Text> returns early
    value * 2
}
```

- `try expr` requires `expr : T | Err<E...>` (or a union with several `Err` alternatives).
  It produces the success type `T`; a union with several success members keeps them
  (`A | B | Err<E>` gives `A | B`), and a bare `Err<E>` gives `Never`.
- On an `Err` runtime value, `try` returns that `Err` value from the enclosing named `fn`
  or lambda. It does not panic and does not run the rest of the function.
- In an annotated function, every propagated `Err<E>` must be accepted by the declared
  return type; otherwise the diagnostic reports `try in fn name: expected ..., got Err<...>`.
- In an unannotated function, propagation contributes the error union to the inferred
  return type: `fn twice(s) { let value = try parse(s); value * 2 }` infers
  `Int | Err<Text>`.
- `try` outside a function, or applied to a type with no `Err` alternative, is a located
  static error.
- `try`, `?`, and `!` compose: `try foo()?` converts RuntimeExceptions with `?` and then
  propagates both checked and runtime error values with `try`; `foo()?!` catches runtime
  failures with `?` and panics on any error with `!`.

## Exhaustive error handling

`match` coverage treats `Err<E>` as a closed one-constructor shape and checks error
unions member by member. A `Bool | Err<Text>` match needs `Err(...)`, `true`, and `false`;
an open success member such as `Int | Err<Text>` needs an `Err(...)` arm plus a covering
success arm (`_` or a binding). Missing arms report the missing witness (for example
`missing Err(_)`), while duplicate or covered `Err` arms report unreachable patterns.
Pattern payloads narrow to `E`, so `Err<Int | Text>` can narrow `e` with `if e is Int` or
nested patterns before accessing it.

## `panic`

`panic("reason")` ends the current computation. It is not catchable by Rasta code, does
not appear in union types, and returns bottom (`Never`) to the type checker.

- It unwinds to the current thread/dread's default panic handler.
- Every panic carries a structured `RastaPanic`: original `reason()`, panic-site
  `location()`, and innermost-first `frames()` of `RastaStackFrame` entries with function
  name, call-site location, and captured `locals`. `stackTraceText()` renders the message
  plus `at function (file:line:col)` lines.
- The handler logs, cleans up, restarts a task, or decides process fate. Execution does
  not resume.
- With no handler installed, the host uncaught path takes over. The CLI prints
  `panic: reason` followed by the located call frames and exits 1.
- Panics in a `dread` child capture the child's frames and go to that child thread's
  handler; the structured scope still joins the remaining children before the panic
  reaches its caller.
- Embedders and tooling can inspect `PolyglotException.getGuestObject()` members:
  `reason`, `location`, `source`, `line`, `column`, `stack_trace`, and `frames`. Each frame
  exposes `function`, `location`, `source`, `line`, `column`, and `locals`; Java API
  callers can use `RastaPanic.reason()`, `location()`, `frames()`, `stackTraceText()`, and
  each frame's `locals()` map directly. Frame locals include user bindings and parameters
  visible at the panic site; interop exposes primitive/text values directly and renders
  richer values for inspection.

Panic is for defects: broken invariants, impossible states, and unwrap-style failures.
Runtime guard examples: divide/modulo by zero, bad enum `succ`/`pred` at the edge, bad
tuple index, struct field mistakes, unbound names, wrong arity/type in bootstrap, and
failed static-checker assumptions. The HM checker removes the static ones; the rest stay
panics.

## Java interop

Foreign methods never throw across the Rasta boundary. The bridge catches at the call
site and turns the result into a value.

### Declared checked exceptions

A Java method whose `throws` clause declares checked `Exception` types becomes:

```text
T m(...) throws E1, E2        ->    fn m(...) -> T | Err<E1 | E2>
() void m(...) throws E1      ->    fn m(...) -> () | Err<E1>
```

The bridge catches only the declared exception types, wraps the payload in `Err`, and
returns the success value on normal completion. Declared exception types are foreign
opaque types; their message/cause methods and fields are available as interop members.
For literal `javaClass("...")` handles the type checker reflects the method at check time
and exposes the same `T | Err<E1 | E2>` signature before execution.

### RuntimeExceptions

An undeclared `RuntimeException` is a defect and **panics**. It is not added to every
foreign signature. `NullPointerException`, `ClassCastException`,
`IndexOutOfBoundsException`, `IllegalStateException`, and similar contract violations go
straight to the thread's default panic handler.

A caller can opt into treating RuntimeExceptions as error values by appending `?` to the
method call:

```rasta
// Java: int bar(...)                      (no checked throws)
bar(...)            // -> Int                  RuntimeException panics
bar(...)?           // -> Int | Err<RuntimeException>

// Java: int foo(...) throws IOException
foo(...)            // -> Int | Err<IOException>
foo(...)?           // -> Int | Err<IOException | RuntimeException>
```

Static typing for literal `javaClass("fully.qualified.Name")` handles reflects the class
at check time: constructors and methods resolve overloads from argument types, return types
map to Rasta types, and declared checked exceptions join the call's `Err<E1 | E2>` union.
Handles from non-literal or unknown class names remain `Dynamic` across the bridge. The
runtime bridge always enforces the same checked/panic split.

Rules:

- `?` on a foreign call adds `RuntimeException` to the error union.
- The base success type stays the same. A method that already returns `T | Err<E...>`
  gets `RuntimeException` appended to its error alternatives (`T | Err<E... | RuntimeException>`).
- If RuntimeException is already a member, the union stays deduplicated.
- `?` affects RuntimeExceptions only. `Error` and other undeclared Throwables still panic.
- `?` is live in bootstrap v0 as postfix syntax on expressions: a Java RuntimeException
  from a foreign call inside the expression is caught and returned as `Err`; checked
  exceptions already arrive as `Err` values from the bridge. RuntimeException escaping a
  plain foreign call panics to the thread/dread default handler.
- Static diagnostics for known FFI handles include mismatched overloads
  (`java: no matching method ...`) and expected/got error union mismatches; passed
  checked-exception types are usable as exception handles (`e.getMessage()`).

### Unwrap with `!`

Appending `!` to an expression unwraps the success side of an anonymous union:

```rasta
// foo(...) : T | Err<IOException | RuntimeException>
foo(...)!            // type: T
```

- Every `| Err<...>` alternative is removed from the signature. `T | Err<E1 | E2>`
  with `!` has type `T`.
- A union with several non-error members keeps them: `A | B | Err<E>` with `!` has type `A | B`.
- A standalone `Err<E>` with `!` has bottom/Never type; reaching it always panics.
- At runtime a success value passes through unchanged. An `Err` value panics immediately.
- Any Java `Exception` or other Throwable carried as the error payload becomes a panic when
  unwrapped. It goes to the current thread/dread's default panic handler.
- `?` and `!` compose: `foo()?!` widens RuntimeExceptions into the error union with `?`,
  then unwraps with `!` to `T`; both checked and runtime failures become panics.
- Live in bootstrap v0: postfix `!` unwraps Rasta and foreign union values; `Err("reason")!`
  panics with reason; non-Err values (`42!`, union payloads) pass through; Java exceptions
  in `Err` payloads panic with their Java message. Static type removal is checked by the HM
  checker. Java FFI behavior and conversions are in [ffi.md](ffi.md).

### Other Throwables

Java `Error` and fatal JVM throwables (`OutOfMemoryError`, `StackOverflowError`,
`LinkageError`, VM errors) always panic. They never appear in `Err` unions. Any
`Throwable` that is neither a declared checked `Exception` nor a RuntimeException escapes
as panic to the thread's default handler.

### Java null

Java null maps to `()` at the foreign boundary, and passing `()` to a reference parameter
passes null. Rasta source stays free of null; optional Java values arrive as unit and can be
checked with pattern matching or `is` design.

## Runtime failures in Rasta

Rasta keeps the same two buckets:

| Failure | Handling |
|---|---|
| Expected/recoverable (`parse`, lookup, validation, checked arithmetic) | `Err<...>` in signature |
| Defect/invariant (`1 / 0`, bad index, illegal state, overflow in plain arithmetic) | `panic` |
| Fatal runtime (allocation, stack, VM) | `panic` |
| Static mistake (type, arity, unbound name) | compile error |

Plain arithmetic on `Int` panics on overflow. Fallible math lives in stdlib (`checkedAdd`,
`checkedDiv`) returning `Err`. Every signature stays honest: panics follow docs and
handler policy, while recoverable failures live in the type.

## CLI wording

- Parse/checker diagnostics: `error: file:line:col: reason`
- Uncaught panic: `panic: reason` followed by `  at function (file:line:col)` frames
- Process exit code: 1 on either
