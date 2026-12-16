# Rasta talk

Blunt tour. Everything here runs in bootstrap v0 unless marked **design**.

## File

`*.rasta`. `//` line comment, `/* ... */` block comment. Semicolons optional; use them, be clear.

```sh
bin/jah run examples/hello.rasta
bin/rastac check examples/hello.rasta
```

## Nada and null

No null. Absence is `nada`. A block or wuk with nothing to say returns `nada`.
`nada` is a value, not a hole.

## Bindings

```rasta
fix x = 10;          // fixed. assign = Clot.
vary y = 20;         // movable. y = 21; fine.
fix x = x + 1;       // shadowing. RHS sees old x.
```

- `fix` = fixed binding. `vary` = movable binding.
- Reassignment searches enclosing scopes.
- `fix`/`vary` always creates in the current scope (shadows).
- Init runs before the new name exists: `fix x = x + 1;` sees old `x`.

## Values

| Type | Literal | Notes |
|---|---|---|
| `Int` | `42`, `-7` | 64-bit (`Long`) |
| `Float` | `3.14` | 64-bit (`Double`); Int promotes in mixed math |
| `Bool` | `true`, `false` | strict. No truthy numbers. |
| `Text` | `"one\nlove"` | escapes: `\n \t \r \" \\` |
| `Nada` | `nada` | no null |
| `Wuk` | `wuk(x) { x }` | first-class function |
| `Clot` | caught `e` | error value with `.message` |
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
- `/` by zero = Clot. `%` by zero = Clot.
- `Text + anything` = concatenation, other side rendered (`"x=" + 10` → `x=10`).
- Everything else strict. `1 + true` = Clot.

## Wuk (functions)

```rasta
wuk add(a, b) {
    a + b            // last expression = value
}

wuk abs(x) {
    if x < 0 { return 0 - x; }
    x;
}

fix sq = wuk(x) { x * x };   // lambda. first-class wuk.
```

- Named `wuk` is a fixed binding, closure over its env. Recursion works.
- Lambda captures live env. Captured `vary` stays live.
- Arity mismatch = Clot.
- Wrong arg count / types = Clot at runtime (bootstrap; checker next).
- Top level runs in order. Then, if a zero-arg `wuk main()` exists, it runs.
- `return` returns early. No return = last expression of body.

## Blocks and scope

`{ ... }` opens a scope. Value = last statement. Empty block = `nada`.
Bodies of `if`, `clot`, `wuk`, `spawn` are blocks.

## If

`if` is an expression. Branch must be `Bool`.

```rasta
fix sign = if n < 0 { "neg" } else if n == 0 { "zero" } else { "pos" };
```

No `else` and condition false → `nada`.

## Clot (errors)

```rasta
fix out = clot {
    brew(9)
} catch e {
    "clot: " + e.message
};
```

`bleed expr` raises a Clot. `clot { } catch e { }` catches only Clots (runtime errors
and explicit `bleed`). `e.message` is the reason. See [clot.md](clot.md).

## Dreads (structured concurrency)

```rasta
dread {
    spawn { job("lookout"); }
    spawn { job("helm"); }
}
print("all joined");
```

All `spawn` blocks run on virtual threads. `dread` waits for all before leaving.
Clot in any child = Clot of the dread. Only `spawn { }` allowed inside `dread`.
No async, no await. See [dreads.md](dreads.md).

## Enums

```rasta
enum Tide { Low, Slack, High }

fix t = Slack;
print(t);            // Tide.Slack
print(Tide.High);    // qualified works too
print(ord(t));       // 1
print(succ(t));      // Tide.High
print(pred(High));   // Tide.Slack
print(Low < Slack);  // true
```

Closed, ordered, first-class values. `ord`, `succ`, `pred`. `< <= > >=` compare ordinal
inside one enum type; mixing enum types is a Clot. No payloads, no inheritance.
See [enums.md](enums.md).

## Tuples

```rasta
fix pair = (1, "love");
print(pair.0);          // 1
print(pair.1);          // love
print(len(pair));       // 2
fix nested = ((1, 2), (3, 4));
print(nested.1.1);      // 4
print((1 + 2, "x"));    // (3, x)
fix one = (42,);        // singleton tuple
```

Immutable, structural equality. Access `.0`, `.1`, ...; chained `.1.1` works. Parenthesize
for grouping normally: `(1 + 2) * 3`. Empty `()` is rejected: use `nada`.

## Structs

```rasta
struct Point { x: Int, y: Int }

fix p = Point { x: 1, y: 2 };
print(p.x + p.y);      // 3
print(p);              // Point { x: 1, y: 2 }
print(p == Point { x: 1, y: 2 });   // true
```

- Nominal. Fields declared with names and types; literal requires every field exactly once.
- Fields read-only in v0; reassign the whole `vary` binding for a new value.
- Missing/unknown field = Clot. Non-struct literal = Clot.
- No methods, no inheritance. Behavior comes from traits/interfaces ([traits.md](traits.md)).
- Field types may be tuples or unions: `struct Vec { a: Int | Text, b: (Int, Text) }`.

## Builtins

| Builtin | Type (spec) | Does |
|---|---|---|
| `print(x)` | `a -> Nada` | writes rendered `x` + newline, returns `nada` |
| `len(x)` | `Text -> Int` or `(a, b, ...) -> Int` | Text or Tuple length |
| `ord(e)` | `Enum -> Int` | enum ordinal, 0-based |
| `succ(e)` | `E -> E` | next enum variant; Clot at last |
| `pred(e)` | `E -> E` | previous enum variant; Clot at first |

## Reserved words (design)

`valahala`, `ref`, `trait`, `interface`, `give`, `is`.

Parser rejects them with a pointer to docs and no silent wrong guess:
[valahala.md](valahala.md), [traits.md](traits.md), [unions.md](unions.md).

## Missing in v0 (blunt)

No lists/maps yet. No loops yet (use recursion). No destructuring yet. No modules/imports yet.
No type checker yet. No bytecode backend yet. No null, no async, no lifetimes, no inheritance.
