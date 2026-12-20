# Java interop

Rasta runs on the JVM and reaches Java classes through the built-in `javaClass` bridge.
Public constructors, methods, and fields are accessible with ordinary Rasta postfix
notation. Java checked exceptions become `Err` values, unchecked runtime exceptions panic
unless caught with `?`, and Java `null` maps to `()`.

## Class handles

`javaClass("fully.qualified.Name")` returns a handle for a public Java class:

```rasta
fn main() {
    let sb = javaClass("java.lang.StringBuilder").new("one");
    sb.append(" love");
    print(sb.toString());          // one love
    print("length = " + sb.length());   // 8

    let xs = javaClass("java.util.ArrayList").new();
    xs.add("lion");
    xs.add("heart");
    print("size = " + xs.size());  // 2
    print(xs.get(0));              // lion
}
```

On a class handle:

- `.new(args...)` invokes a public constructor and returns an instance handle. `.new()`
  selects the zero-argument constructor.
- `.staticMethod(args...)` calls a public static method.
- `.STATIC_FIELD` reads a public static field.

On an instance handle:

- `.method(args...)` calls a public instance method, including inherited public methods
  such as `toString` and `getMessage`.
- `.field` reads a public field.
- The handle is a first-class value: bind it, pass it, return it, or store it.

Overloads are selected by arity and argument compatibility. Because any Rasta function
can be called in postfix form, reflection and other helper functions also work on foreign
handles, for example `list.reflect().kind`.

## Static checking for literal class names

When the class name is a literal string, the type checker reflects the Java class during
checking. It resolves constructors, methods, fields, and overloads, maps return types to
Rasta types, and records declared checked exceptions in the call's error union. This lets
the checker diagnose mismatched overloads and error types before execution:

```rasta
let parsed = javaClass("java.lang.Integer").parseInt("42")!;   // Int
print(parsed);
```

When the class name is computed or unknown to the checker, the handle stays dynamic across
the bridge and overload resolution happens at runtime. The runtime bridge always enforces
the same conversions and exception rules.

## Value conversions

| Rasta value | Java value |
|---|---|
| `()` | `null` for reference parameters; Java `null` returns `()` |
| `Int` | `long`, `int`, `short`, `byte`, and boxed forms, narrowed when an overload needs it |
| `Float` | `double`, `float`, and boxed forms |
| `Bool` | `boolean` and `Boolean` |
| `Text` | `String` and `CharSequence` |
| Instance handle | The underlying Java object or its supertypes/interfaces |
| Class handle | `Class` |

Java primitive returns map back to `Int`, `Float`, and `Bool`, and `String`/`char` values
map to `Text`. Other Java objects, including exception objects, arrive as foreign handles
whose public methods and fields stay available.

Java `null` becomes `()`, and passing `()` to a reference parameter passes `null`.
Rasta source has no null value of its own; expected absence uses `T | ()`.

## Exceptions

Java throws are translated at every call site so exceptions never unwind across the Rasta
boundary:

- A method or constructor whose `throws` clause declares a checked `Exception` returns
  `T | Err<E1 | E2>` (or `() | Err<E>` for `void` methods). The bridge catches those
  declared types and returns them in `Err`.
- An unchecked `RuntimeException` panics to the current thread or dread's default panic
  handler.
- Appending `?` to a foreign call catches `RuntimeException` and returns it as
  `Err<RuntimeException>` instead of panicking. Existing checked exception alternatives
  stay in the error union.
- Java `Error` and fatal JVM throwables always panic.

```rasta
fn main() {
    let missing = javaClass("java.lang.Class").forName("no.such.Class");
    match missing {
        Err(error) => print("checked: " + error.getMessage()),
        value => print("loaded: " + value),
    }

    let bad = javaClass("java.lang.Integer").parseInt("nope")?;
    match bad {
        Err(error) => print("runtime caught: " + error.getMessage()),
        value => print("parsed: " + value),
    }
}
```

`try` propagates errors out of the enclosing function, `!` unwraps the success value and
panics on any `Err` payload, and `?` only widens the error union with
`RuntimeException`. See [Errors and panics](errors-and-panics.md) for the full composition
rules and static checking details.

## Reflection on foreign values

Calling `.reflect()` on a foreign value returns metadata with kind `foreign` and the Java
class name:

```rasta
let list = javaClass("java.util.ArrayList").new();
print(list.reflect().kind);   // foreign
```

See [Reflection](reflection.md) for metadata fields and the [Java FFI reference](https://github.com/fralalonde/rasta/blob/main/doc/ffi.md)
for the complete conversion table.

## Limits

The bootstrap bridge reaches public APIs by class name through the runtime class loader.
Private and protected members are outside the bridge, and Java varargs are not part of
the bootstrap calling model. Rasta composite values such as structs, tuples, and unions
stay on the Rasta side of the boundary; pass primitives, text, unit, and Java handles.
Wrapping Rasta records for Java callers is future work.

## Summary

- `javaClass("...")` exposes public Java constructors, methods, and fields as handles and
  postfix calls.
- Literal class names are reflected statically for overloads, return types, and checked
  exceptions; computed class names stay dynamic.
- Checked exceptions become `Err` values; unchecked exceptions panic unless `?` catches
  them as `Err<RuntimeException>`.
- Java `null` maps to `()`.

Next, [Reflection](reflection.md) describes runtime metadata for Rasta and foreign values.
