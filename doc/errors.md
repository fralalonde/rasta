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

## `panic`

`panic("reason")` ends the current computation. It is not catchable by Rasta code, does
not appear in union types, and returns bottom (`Never`) to the type checker.

- It unwinds to the current thread/dread's default panic handler.
- The handler receives the panic message, location, and cause/backtrace when available.
- The handler logs, cleans up, restarts a task, or decides process fate. Execution does
  not resume.
- With no handler installed, the host uncaught path takes over. The CLI prints
  `panic: ...` and exits 1.
- Panics in a `dread` child go to that child thread's handler; the structured scope still
  joins the remaining children before the panic reaches its caller.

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
opaque types; their message/cause fields are available as interop members.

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
- Uncaught panic: `panic: reason`
- Process exit code: 1 on either
