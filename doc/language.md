# Rasta talk

Blunt tour. Everything here runs in bootstrap v0 unless marked **planned**.

## File

`*.rasta`. `//` line comment, `/* ... */` block comment. Semicolons optional; use them, be clear.

```sh
bin/jah run examples/hello.rasta
bin/rastac check examples/hello.rasta
```

## Nada and null

No null. Absence is `nada`. A block or wuk with nothing to say returns `nada`.
`nada` is a value, not a hole. Java `null` never enters Rasta.

## Bindings

```rasta
fi x = 10;          // fixed. assign = Clot.
vary y = 20;        // movable. y = 21; fine.
fi x = x + 1;       // shadowing. RHS sees old x.
```

- `fi` = fixed binding. `vary` = movable binding.
- Reassignment searches enclosing scopes.
- `fi`/`vary` always creates in the current scope (shadows).
- Init runs before the new name exists: `fi x = x + 1;` sees old `x`.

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

Strict at runtime in bootstrap. HM types are spec, see [inference.md](inference.md).

## Operators

High → low precedence:

1. unary: `!x`, `-x`
2. `* / %`
3. `+ -`
4. `< <= > >=` (numbers or Text; Text compares lexicographic)
5. `== !=` (numeric compare across Int/Float; other values by equality)
6. `&&`
7. `||`

- `&&`, `||` short-circuit and demand `Bool`.
- `/` by zero = Clot. `%` by zero = Clot.
- `Text + anything` = concatenation, other side rendered (`"x=" + 10` → `x=10`). Not symmetric magic for math: `1 + "x"` also joins, numbers stay numbers.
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

fi sq = wuk(x) { x * x };   // lambda. first-class wuk.
```

- Named `wuk` is a fixed binding, closure over its env. Recursion works.
- Lambda captures live env. Captured `vary` stays live.
- Arity mismatch = Clot.
- Wrong arg count / types = Clot at runtime (bootstrap).
- Top level runs in order. Then, if a zero-arg `wuk main()` exists, it runs.
- `return` returns early. No return = last expression of body.

## Blocks and scope

`{ ... }` opens a scope. Value = last statement. Empty block = `nada`.
Bodies of `if`, `clot`, `wuk`, `spawn` are blocks.

## If

`if` is an expression. Branch must be `Bool`.

```rasta
fi sign = if n < 0 { "neg" } else if n == 0 { "zero" } else { "pos" };
```

No `else` and condition false → `nada`.

## Clot (errors)

```rasta
fi out = clot {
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
    spawn { job("lion"); }
    spawn { job("judah"); }
}
print("all joined");
```

All `spawn` blocks run on virtual threads. `dread` waits for all before leaving.
Clot in any child = Clot of the dread. Only `spawn { }` allowed inside `dread`.
No async, no await. See [dreads.md](dreads.md).

## Builtins

| Builtin | Type (spec) | Does |
|---|---|---|
| `print(x)` | `a -> Nada` | writes rendered `x` + newline, returns `nada` |
| `len(t)` | `Text -> Int` | Text length. Non-Text = Clot |

## Reserved words (not live)

`valahala`, `ref`, `selecta`, `marley`.

Parser rejects them with a pointer to docs. No silent wrong guess.
See [valahala.md](valahala.md), [selecta.md](selecta.md), [marley.md](marley.md).

## Missing in v0 (blunt)

No lists/maps/structs yet. No loops yet (use recursion). No modules/imports yet.
No type checker yet. No bytecode backend yet. No null, no async, no lifetimes — by design.
