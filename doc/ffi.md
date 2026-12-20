# Java and Rust FFI

Java classes, constructors, methods, and public fields are reachable from Rasta at
runtime through the `javaClass` bridge and normal postfix method notation. Rust cdylibs
load through `rustLibrary(path)` and the explicit stable ABI described in
[rust-ffi.md](rust-ffi.md).

```rasta
let sb = javaClass("java.lang.StringBuilder").new("one");
sb.append(" love");
print(sb.toString());
print(sb.length());

let xs = javaClass("java.util.ArrayList").new();
xs.add("lion");
print(xs.size());
```

## Handles

- `javaClass("fully.qualified.Name")` returns a Java class handle.
- On a class handle:
  - `.new(args...)` constructs an instance (overload selected by arity and argument types).
  - `.staticMethod(args...)` calls a public static method.
  - `.STATIC_FIELD` reads a public static field.
- On an instance:
  - `.publicField` reads a public field.
  - `.method(args...)` calls a public instance method; overloads resolve by arity and
    argument compatibility.
  - `.toString()`, `.getMessage()`, and other inherited public methods work.
- Because every Rasta function also supports postfix calls (`value.fn(args)`), reflection
  helpers stay available on foreign values too: `list.reflect().kind`.

## Value conversion

| Rasta | Java |
|---|---|
| `()` | `null` for reference parameters; Java `null` returns `()` |
| `Int` | `long`, `int`, `short`, `byte`, and boxed forms (narrowing only when the overload needs it) |
| `Float` | `double`, `float`, boxed forms |
| `Bool` | `boolean`, `Boolean` |
| `Text` | `String`, `CharSequence` |
| Java object handle | underlying object or its supertypes/interfaces |
| Java class handle | `Class` |

Java `byte`/`short`/`int`/`long`/`float`/`double`/`boolean`/`char` returns map to Rasta
`Int`/`Float`/`Bool`/`Text`. Other objects (including exceptions) are wrapped as foreign
handles; methods and fields stay available on them.

## Errors and unchecked calls

- A Java method or constructor that throws a checked `Exception` returns
  `Err(foreignExceptionValue)` instead of throwing across the boundary.
- A Java `RuntimeException` panics by default and goes to the current thread/dread's
  default handler.
- Appending `?` to a foreign call catches RuntimeExceptions as `Err` values too:

```rasta
let parsed = javaClass("java.lang.Integer").parseInt("42")!;     // Int
let bad = javaClass("java.lang.Integer").parseInt("nope")?;      // Err(NumberFormatException)
let missing = javaClass("java.lang.Class").forName("no.such");   // Err(ClassNotFoundException) or class
```

`?` adds `RuntimeException` to the call's error union; if the call already has checked
error alternatives they stay in the union. `!` unwraps the union success value and panics
on any `Err` payload, including Java exceptions. `Error` and fatal JVM throwables always
panic.

## Static checking

Literal `javaClass("fully.qualified.Name")` handles are reflected during type checking:
constructors, static/instance methods, fields, overload resolution, return types, and
declared checked exceptions all contribute to the static call type. For example
`javaClass("java.lang.Class").forName(name)` has static type
`java.lang.Class | Err<ClassNotFoundException>`, while
`javaClass("java.lang.Integer").parseInt("nope")?` has type
`Int | Err<RuntimeException>`. Literal handles for classes absent from the checker's
classpath, and handles produced from non-literal expressions, remain `Dynamic` for the
bridge to resolve at runtime. Fields and methods on exception values returned in `Err`
are reflected from the exception class.

## Notes

- Public API only. Private/protected members and varargs are outside bootstrap v0.
- Classes are resolved by class name through the runtime class loader.
- Values crossing the bridge are converted as above; unsupported Rasta values (structs,
  tuples, unions) are passed as Java `Object` only through an explicit bridge wrapper later.
- Exception-union static rules and `try`/`?`/`!` composition are in [errors.md](errors.md).
- Rust native FFI v1 (`rustLibrary`, handles, `Err`/panic mapping, and `Jahfile` cargo build
  integration) is documented in [rust-ffi.md](rust-ffi.md).
