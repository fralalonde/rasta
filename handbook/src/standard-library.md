# Standard library

Rasta's standard library is a small set of modules under the `std` namespace. The
modules are written in Rasta on top of a compact set of core builtins, native Text
methods, and the Java interoperability bridge. Every module is imported explicitly.

Each standard-library module has a runnable example under `examples/stdlib/` in the
repository, and the combined tour is `examples/stdlib.rasta`.

## Module overview

| Module | Purpose |
|---|---|
| `std.core` | Optional helpers, error helpers, and identity |
| `std.math` | Integer arithmetic and number helpers |
| `std.collections` | Persistent generic `List`, `Map`, and `Set` |
| `std.text` | Trimming, case, search, slicing, splitting, parsing |
| `std.io` | Standard output, standard error, and line input helpers |
| `std.fs` | Explicit `Err<IOException>` file helpers |
| `std.os` | Environment, working directory, home, separators, CPU count |
| `std.time` | Clocks and checked sleep |
| `std.sync` | Channels and atomic counters |
| `std.test` | Assertions for tests |

Compiler builtins and native Text methods remain ambient; the modules package reusable
Rasta-level helpers over them.

## `std.core`

Optional values are `T | ()` and error results are `T | Err<E>`. `std.core` provides
helpers for both:

```rasta
use std.core.{ isPresent, unwrapOr, mapOptional, unwrapOrErr, mapErr, identity };

fn main() {
    let present: Int | () = 5;
    let missing: Int | () = ();

    print(isPresent(present));                  // true
    print(unwrapOr(missing, 9));                // 9
    print(unwrapOr(mapOptional(present, fn(x) { x * 2 }), 0));   // 10

    let failure: Int | Err<Text> = Err("boom");
    print(unwrapOrErr(failure, 0));             // 0
    print(identity("love"));                    // love
}
```

Functions:

- `identity<T>(value: T) -> T`
- `isPresent<T>(value: T | ()) -> Bool`
- `unwrapOr<T>(value: T | (), fallback: T) -> T`
- `mapOptional<T, U>(value: T | (), f: T -> U) -> U | ()`
- `unwrapOrErr<T, E>(value: T | Err<E>, fallback: T) -> T`
- `mapErr<T, E, F>(value: T | Err<E>, f: E -> F) -> T | Err<F>`

## `std.math`

Integer arithmetic helpers:

```rasta
use std.math.{ double, square, abs, min, max, clamp, isEven, isOdd, pow };

fn main() {
    print(double(6));      // 12
    print(square(7));      // 49
    print(abs(-8));        // 8
    print(min(9, 4));      // 4
    print(max(9, 4));      // 9
    print(clamp(12, 0, 10));   // 10
    print(isEven(10));     // true
    print(isOdd(10));      // false
    print(pow(2, 10));     // 1024
}
```

## `std.collections`

Persistent, generic collections built with declared unions and functions:

- `List<T>` uses `List.Nil` and `List.Cons(head, tail)` with `empty`, `cons`,
  `singleton`, `isEmpty`, `len`, `head`, `tail`, `listGet`, `append`, `reverse`,
  `contains`, `map`, `filter`, and `fold`.
- `Map<K, V>` is an association-list map with `emptyMap`, `mapSet`, `mapGet`,
  `mapContainsKey`, and `mapLen`.
- `Set<T>` is a list-backed set with `emptySet`, `setAdd`, `setHas`, and `setLen`.

```rasta
use std.collections.{
    List, cons, head, listGet, len, map, fold,
    Map, emptyMap, mapSet, mapGet, mapLen,
    Set, emptySet, setAdd, setHas, setLen
};

fn main() {
    let xs = cons(1, cons(2, cons(3, List.Nil)));
    print(len(xs));                          // 3
    print(head(xs)!);                        // 1
    print(listGet(xs, 1)!);                  // 2
    print(len(map(xs, fn(x) { x * 2 })));    // 3

    let total = fold(xs, 0, fn(pair: (Int, Int)) { pair.0 + pair.1 });
    print(total);                            // 6

    let m = mapSet(mapSet(emptyMap(), "one", 1), "two", 2);
    print(mapLen(m));                        // 2
    print(mapGet(m, "two")!);                // 2

    let s = setAdd(setAdd(emptySet(), "a"), "b");
    print(setLen(s));                        // 2
    print(setHas(s, "a"));                   // true
}
```

`fold` takes a tuple callback whose elements are the accumulator and the current item.
`head`, `listGet`, and `mapGet` return `T | ()` optionals. Handle absence with a `match`
on `()` or use `std.core.unwrapOr` when a fallback is suitable.

## `std.text`

`std.text` wraps the native Text methods and adds splitting, joining, and parsing:

```rasta
use std.collections.len;
use std.text.{
    trim, upper, lower, contains, startsWith, endsWith, replace, indexOf,
    substring, repeat, split, join, parseInt
};

fn main() {
    let clean = trim("  One Love  ");
    print(clean);                     // One Love
    print(upper(clean));              // ONE LOVE
    print(lower(clean));              // one love
    print(contains(clean, "Love"));   // true
    print(startsWith(clean, "One"));  // true
    print(endsWith(clean, "Love"));   // true
    print(replace(clean, "Love", "Rasta"));   // One Rasta
    print(indexOf(clean, "Love"));    // 4
    print(substring(clean, 0, 3)!);   // One
    print(repeat("ha", 3));           // hahaha

    let parts = split("one,love,rasta", ",");
    print(len(parts));                // 3
    print(join(parts, " + "));        // one + love + rasta
    print(parseInt("42")! + 1);       // 43
}
```

- `substring(text, start, end) -> Text | Err<Text>` reports explicit bounds errors.
- `parseInt(text) -> Int | Err<RuntimeException>` rejects invalid integer text.
- Native Text methods include `.length`, `.trim()`, `.upper()`, `.lower()`,
  `.contains(part)`, `.startsWith(prefix)`, `.endsWith(suffix)`, `.replace(from, to)`,
  `.substring(start, end)`, `.indexOf(part)`, and `.repeat(count)`.

## `std.io`

```rasta
use std.io.{ println, printRaw, eprintln };

fn main() {
    printRaw("std.io:");
    println(" stdout works");
    eprintln("std.io: stderr works");
}
```

`std.io` provides `println`, `printRaw`, `eprintln`, `eprint`, and
`readLine() -> Text | ()`. The input helper returns `()` at end of input. The builtins
`print`, `writeRaw`, `writeErr`, `writeErrLine`, and `readln` remain available directly.

## `std.fs`

File helpers expose existence and type checks as `Bool` and fallible operations as
`Err<IOException>`:

```rasta
use std.fs.{ exists, isFile, writeText, appendText, readText, delete };

fn main() {
    let path = "rasta-example.tmp";
    writeText(path, "one")!;
    appendText(path, " love")!;
    print(exists(path));        // true
    print(isFile(path));        // true
    print(readText(path)!);     // one love
    print(delete(path));        // true
    print(exists(path));        // false
}
```

The module also provides `isDirectory` and `mkdirs`. Use `!`, `try`, or `match` to handle
the explicit `Err` results.

## `std.os`

`std.os` exposes process and environment metadata:

- `env(name) -> Text | ()`
- `cwd() -> Text`
- `home() -> Text`
- `lineSeparator() -> Text`
- `cpuCount() -> Int`

```rasta
use std.os.{ env, cwd };

fn main() {
    print(cwd().length > 0);   // true
    match env("RASTA_MISSING_EXAMPLE") {
        () => print("missing"),
        value => print("found " + value),
    }
}
```

The ambient builtin `getenv(name)` also returns `Text | ()`.

## `std.time`

- `nowMillis() -> Int`
- `nanoTime() -> Int`
- `sleep(millis) -> () | Err<InterruptedException>`

```rasta
use std.time.{ nowMillis, nanoTime, sleep };

fn main() {
    print(nowMillis() > 0);    // true
    print(nanoTime() != 0);    // true
    match sleep(1) {
        Err(error) => print("sleep interrupted"),
        () => print("slept"),   // slept
    }
}
```

## `std.sync`

`std.sync` wraps the native channel and atomic runtime:

```rasta
use std.sync.{
    newChannel, send, receive, newAtomic, atomicValue, atomicAdd, atomicIncrement
};

fn main() {
    let channel = newChannel();
    send(channel, "hello");
    print(receive(channel));         // hello

    let cell = newAtomic(5);
    print(atomicValue(cell));        // 5
    print(atomicAdd(cell, 3));       // 8
    print(atomicIncrement(cell));    // 9
    print(atomicValue(cell));        // 9
}
```

Channels block on send/receive and provide ordering between tasks. `std.sync` is useful
inside `dread` scopes; see [Structured concurrency with dreads](dreads.md).

## `std.test`

`std.test` provides assertion helpers for tests run by `jah test` or `rasta test`:

```rasta
use std.test.{ assertTrue, assertFalse, assertEqual, assertNotEqual };

fn main() {
    assertTrue(2 + 2 == 4, "math");
    assertFalse(1 == 2, "inequality");
    assertEqual(6 * 7, 42, "answer");
    assertNotEqual("one", "two", "text");
    print("std.test assertions ok");
}
```

The module also exports `fail(message)`. A failed assertion panics with
`assertion failed: <message>`. The [Testing](testing.md) chapter covers test discovery
and output.

## Builtin reference

The core builtins stay small: `print`, `readln`, `getenv`, `writeRaw`, `writeErr`,
`writeErrLine`, `panic`, `Err`, `len`, `ord`, `succ`, `pred`, `discriminant`, `reflect`,
`channel`, `atomic`, and `javaClass`. See the
[language reference](https://github.com/fralalonde/rasta/blob/main/doc/language.md) and
[standard library reference](https://github.com/fralalonde/rasta/blob/main/doc/stdlib.md)
for the full tables.

## Summary

- Standard-library modules live under `std` and are imported explicitly.
- `std.core`, `std.math`, `std.collections`, `std.text`, `std.io`, `std.fs`, `std.os`,
  `std.time`, `std.sync`, and `std.test` cover the common building blocks.
- Fallible helpers such as `readText`, `substring`, `parseInt`, and `sleep` return
  explicit `Err` unions.
- Run the per-module examples under `examples/stdlib/` to explore each module directly.

Next, [Bitsets](bitsets.md) covers compact fixed-domain sets.
