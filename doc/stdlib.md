# Standard library v0

Bundled modules live under the `std` namespace and are imported explicitly. The standard
library is written in Rasta on top of documented core builtins, native Text methods, and
the Java FFI bridge. Each module has a runnable example under `examples/stdlib/`, and the
combined tour is [examples/stdlib.rasta](../examples/stdlib.rasta).

```rasta
use std.collections.{ List, cons, len };
use std.text.upper;
use std.test.assertEqual;

let words = cons("one", cons("love", List.Nil));
assertEqual(len(words), 2, "two words");
print(upper("rasta"));
```

## Modules

### `std.core`

Example: [examples/stdlib/core.rasta](../examples/stdlib/core.rasta)

Optional and error helpers plus small generic utilities:

- `identity<T>(value: T) -> T`
- `isPresent<T>(value: T | ()) -> Bool`
- `unwrapOr<T>(value: T | (), fallback: T) -> T`
- `mapOptional<T, U>(value: T | (), f: T -> U) -> U | ()`
- `unwrapOrErr<T, E>(value: T | Err<E>, fallback: T) -> T`
- `mapErr<T, E, F>(value: T | Err<E>, f: E -> F) -> T | Err<F>`

### `std.math`

Example: [examples/stdlib/math.rasta](../examples/stdlib/math.rasta)

Integer math helpers: `double`, `square`, `abs`, `min`, `max`, `clamp`, `isEven`,
`isOdd`, `pow`.

### `std.collections`

Example: [examples/stdlib/collections.rasta](../examples/stdlib/collections.rasta)

Persistent generic collections:

- `List<T>` — `List.Nil` / `List.Cons(head, tail)` with `empty`, `cons`, `singleton`,
  `isEmpty`, `len`, `head`, `tail`, `listGet`, `append`, `reverse`, `contains`, `map`,
  `filter`, `fold`.
- `Map<K, V>` — association-list map with `emptyMap`, `mapSet`, `mapGet`,
  `mapContainsKey`, `mapLen`.
- `Set<T>` — list-backed set with `emptySet`, `setAdd`, `setHas`, `setLen`.

`fold` takes a tuple callback: `fold(list, initial, fn(pair: (A, T)) { ... })`.

### `std.text`

Example: [examples/stdlib/text.rasta](../examples/stdlib/text.rasta)

Text helpers over native Text methods:

- `isEmpty`, `trim`, `upper`, `lower`
- `contains`, `startsWith`, `endsWith`, `replace`, `indexOf`
- `substring(text, start, end) -> Text | Err<Text>` with explicit bounds errors
- `repeat`, `split`, `join`
- `parseInt(text) -> Int | Err<RuntimeException>`

### `std.io`

Example: [examples/stdlib/io.rasta](../examples/stdlib/io.rasta)

- `println`, `printRaw`, `eprintln`, `eprint`
- `readLine() -> Text | ()` reading from the language context stdin

### `std.fs`

Example: [examples/stdlib/fs.rasta](../examples/stdlib/fs.rasta)

Explicit `Err`-typed file helpers:

- `exists`, `isFile`, `isDirectory`, `mkdirs`, `delete`
- `readText(path) -> Text | Err<IOException>`
- `writeText(path, text) -> () | Err<IOException>`
- `appendText(path, text) -> () | Err<IOException>`

### `std.os`

Example: [examples/stdlib/os.rasta](../examples/stdlib/os.rasta)

- `env(name) -> Text | ()`, `cwd()`, `home()`, `lineSeparator()`, `cpuCount()`

### `std.time`

Example: [examples/stdlib/time.rasta](../examples/stdlib/time.rasta)

- `nowMillis()`, `nanoTime()`, `sleep(millis) -> () | Err<InterruptedException>`

### `std.sync`

Example: [examples/stdlib/sync.rasta](../examples/stdlib/sync.rasta)

Layered on the native channel and atomic runtime:

- `newChannel`, `send`, `receive`
- `newAtomic`, `atomicValue`, `atomicAdd`, `atomicIncrement`

### `std.test`

Example: [examples/stdlib/test.rasta](../examples/stdlib/test.rasta)

- `fail(message)`, `assertTrue`, `assertFalse`, `assertEqual`, `assertNotEqual`

Failed assertions panic with `assertion failed: <message>`.

## Core builtins and Text methods

Core builtins stay small and documented: `print`, `readln`, `getenv`, `writeRaw`,
`writeErr`, `writeErrLine`, `panic`, `Err`, `len`, `ord`, `succ`, `pred`, `discriminant`,
`reflect`, `javaClass`, `channel`, and `atomic`.

Native Text methods are available in postfix form: `.length`, `.trim()`, `.upper()`,
`.lower()`, `.contains(part)`, `.startsWith(prefix)`, `.endsWith(suffix)`,
`.replace(from, to)`, `.substring(start, end)`, `.indexOf(part)`, and `.repeat(count)`.

## Tests

`jah test` discovers and runs:

- every `.rasta` file below `tests/` when present;
- `*_test.rasta` files elsewhere in the target directory;
- an explicit file passed to `jah test <file.rasta>`.

Each file runs as a normal Rasta program with its module graph. Passing files print
`ok: <path>`, failures print `not ok: <path>` plus diagnostics, and a passing run ends
with `irie: <n> tests passed`.

## Future additions

Generic trait-based iterators, bounded/selectable channels, timeout and cancellation
helpers, richer OS/process metadata, and broader text/collection APIs remain future
standard-library work.
