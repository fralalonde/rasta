# Rust native FFI

> **Status: parked for offline review.** The initial ABI v1 bridge, example crate,
> tests, and packaging remain in place. Further design and extensions wait on review;
> treat this document as the current plan.
Rasta loads real Rust `cdylib` libraries through `rustLibrary(path)` and a small, explicit
C ABI (version 1). The bridge uses
[Java's Foreign Function & Memory API](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/package-summary.html)
and keeps every boundary value, result, panic, and opaque handle visible.

```rasta
let lib = rustLibrary("examples/rust-ffi/native");
print(lib.add(20, 22));
print(lib.greet("Rasta"));

let counter = lib.counterNew(10);
print(lib.counterAdd(counter, 5));
print(counter.release());

match lib.checkedDivide(10, 0) {
    Err(message) => print("recovered: " + message),
    value => print(value),
}
```

`examples/rust-ffi/native` is a real Rust crate with `crate-type = ["cdylib"]`; run
`python3 scripts/build_rust_ffi.py` or `jah build` to build it, then run
`bin/jah run examples/rust-ffi.rasta`.

## ABI v1

The shared header is `examples/rust-ffi/native/include/rasta_ffi.h`.

```c
typedef struct RastaValue {
    uint32_t tag;
    uint32_t flags;
    uint64_t payload;
    uint64_t length;
} RastaValue; /* 24 bytes */

typedef int32_t (*RastaFfiFunction)(const RastaValue *args,
                                    uint32_t argc,
                                    RastaValue *out);
```

| Field | Meaning |
|---|---|
| `tag` | `0` unit, `1` Int (`i64`), `2` Float (`f64` bits), `3` Bool, `4` Text, `5` Handle |
| `flags` | bit `0` borrowed Text input, bit `1` owned Text output |
| `payload` | integer bits, float bits, bool, handle id, or UTF-8 text pointer |
| `length` | UTF-8 byte length for Text |

### Exports

- `rasta_ffi_abi_version() -> uint32_t` must return `1`. The loader checks it when present.
- `rasta_ffi_release(RastaValue *out) -> int32_t` frees an owned returned value. The
  runtime copies returned text, then calls this when `flags & 2` is set.
- `rasta_ffi_drop_handle(uint64_t handle) -> int32_t` releases an opaque handle.
- Each callable symbol has the `RastaFfiFunction` signature. Rasta resolves a camelCase
  member `lib.checkedDivide` to `rasta_checked_divide`, and also accepts exact symbol names.

Status codes returned by callable symbols:

| Status | Rasta result |
|---|---|
| `0` Ok | decoded `out` value |
| `1` Err | `Err(decoded out payload)` (for example `Err("divide by zero")`) |
| `2` Panic | `panic(decoded out message)` |

Rust functions use `std::panic::catch_unwind` at the boundary so panics never unwind across
`extern "C"`. The example crate maps a Rust panic to status `2`, recoverable `Err(String)` to
status `1`, and owned UTF-8 text to status `0` with `FLAG_OWNED`.

## Boundary conversions

| Rasta | Rust ABI |
|---|---|
| `()` | tag `0` |
| `Int` | tag `1`, `int64_t` |
| `Float` | tag `2`, `double` bits |
| `Bool` | tag `3`, `0`/`1` |
| `Text` | tag `4`, borrowed UTF-8 pointer/length in, owned or borrowed pointer/length out |
| Rust handle | tag `5`, `uint64_t` opaque id |
| `Err(value)` | status `1` plus the payload value |
| Rust `panic!` | status `2` plus message, raised as a Rasta panic |

Other Rasta values (structs, unions, tuples, functions, refs) fail at the boundary with a
clear panic; they never escape as implicit native pointers.

## Handles and ownership

- Handles returned by a Rust function transfer ownership to the Rasta caller.
- Passing a handle back to Rust borrows it for that call. The callable receives the id and
  uses the library's own registry/state.
- Rasta handles expose `.release()`, which calls `rasta_ffi_drop_handle` exactly once. A
  second call returns `false`. Passing a released handle to Rust panics before the call.
- The JVM garbage collector owns only the Java wrapper and byte buffers; native resources
  live in Rust tables and use explicit ownership. `RastaRustLibrary` keeps the loaded
  library arena alive for the process lifetime.
- Calls are synchronous on the calling Rasta thread, including `dread` virtual threads.
  Rust libraries own their synchronization with `Mutex`, atomics, or thread-local state.
  The example counter registry uses a `Mutex<HashMap<u64, i64>>` and atomic ids.

## Loading, lookup, and build integration

`rustLibrary(path)` accepts a shared library file or a crate directory. Relative paths
resolve from the working directory and then walk parent directories, so examples run from
the repository root, subdirectories, or archive roots. Crate directories choose the first
shared library under `target/release`, then `target/debug`. Loaded libraries are cached by
canonical path.

KDL `Jahfile` build integration declares crates under `native { rust "path" }` (or top-level
`rust "path"`):

```kdl
project {
    name "myapp"
    entry "src/main.rasta"
    native {
        rust "native/counter"
    }
}
```

`jah build` runs `cargo build --release --manifest-path <crate>/Cargo.toml` for every
declared crate before invoking embedded Maven, and stops with the cargo status on failure.
The environment variable `CARGO` selects the cargo executable.

## Threading and lifetime rules

- Returned text is valid until the runtime copies it inside the call; `rasta_ffi_release`
  frees owned text immediately after decoding.
- Input text is borrowed for the duration of the call and must not be retained by Rust.
- Returned handles remain valid until released or until the native library drops them.
- Library failures and malformed values become Rasta panics; checked failures belong in
  status `1` and Rasta `Err`.

## Deferred

Callbacks, struct/tuple/union crossing, generated bindings, async runtime bridging, and
stable cross-crate ABI helper packages wait for actor and module boundaries. The current ABI
keeps functions, explicit handles, UTF-8 text, primitives, recoverable errors, and panics
stable.
