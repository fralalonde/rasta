# Rust native FFI — plan

> **Status: planned and parked for offline review.** The initial Rust FFI v1
> implementation was rolled back to this plan. Use this document as the design
> starting point for the review.

Rust native FFI should let Rasta load real Rust `cdylib` libraries through a small,
explicit C ABI while keeping ownership, errors, and panics visible.

Target shape:

```rasta
let lib = rustLibrary("native/counter");
print(lib.add(20, 22));

let counter = lib.counterNew(10);
print(lib.counterAdd(counter, 5));
print(counter.release());

match lib.checkedDivide(10, 0) {
    Err(message) => print("recovered: " + message),
    value => print(value),
}
```

## Planned ABI (v1 proposal)

The shared header would define a tagged boundary value:

```c
typedef struct RastaValue {
    uint32_t tag;     /* 0 unit, 1 Int, 2 Float, 3 Bool, 4 Text, 5 Handle */
    uint32_t flags;   /* bit 0 borrowed Text input, bit 1 owned Text output */
    uint64_t payload; /* integer bits, float bits, bool, handle id, or text pointer */
    uint64_t length;  /* UTF-8 byte length for Text */
} RastaValue;

typedef int32_t (*RastaFfiFunction)(const RastaValue *args,
                                    uint32_t argc,
                                    RastaValue *out);
```

Planned status codes:

| Status | Rasta result |
|---|---|
| `0` Ok | decoded `out` value |
| `1` Err | `Err(decoded out payload)` |
| `2` Panic | Rasta panic with the decoded message |

Planned exports:

- `rasta_ffi_abi_version() -> uint32_t` returns `1`.
- `rasta_ffi_release(RastaValue *out)` frees owned returned text.
- `rasta_ffi_drop_handle(uint64_t handle)` releases an opaque handle.
- Callable symbols use the `RastaFfiFunction` signature and resolve from camelCase or
  exact exported names.

## Planned ownership and safety

- Returned handles transfer ownership to the Rasta caller.
- Passing a handle back borrows it for that call.
- Rasta handles expose `.release()` for one explicit native drop.
- Released handles fail before crossing the boundary.
- Input text is borrowed for the call; returned text is copied and released.
- The runtime keeps native resources outside JVM garbage collection.
- Calls are synchronous on the calling Rasta thread; Rust libraries own their internal
  synchronization with mutexes, atomics, or thread-local state.
- Rust functions use `catch_unwind` so panics never unwind across `extern "C"`.

## Planned loading and build integration

- `rustLibrary(path)` would accept a shared library file or crate directory and search
  `target/release` then `target/debug`, with relative paths resolved from the working
  directory and parent directories.
- KDL `Jahfile` would declare crates under `native { rust "path" }`.
- `jah build` would run `cargo build --release` for declared crates before embedded Maven.
- Release packaging would include the example crate, built host cdylib, and tests.

## Planned slices

1. ABI specification, boundary values, primitive/text conversions, and pure functions.
2. Opaque handles with explicit `.release()` and ownership rules.
3. Rust `Result`/panic mapping into Rasta `Err`/panic values.
4. Library loading, symbol lookup, `Jahfile` cargo build integration, and real example
   cdylib with tests and packaging.
5. Callbacks, richer values, stable helper crate, and bindings generation only after the
   ownership model and ABI review.

Exit criterion: a real Rust cdylib crate with functions, handles, recoverable errors, and
panic mapping is importable, tested, and packaged predictably.
