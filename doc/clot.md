# Clot

Error in Rasta = **Clot** (as in bloodclot). No null. No checked-exception ceremony.

## Blunt rules

- `bleed expr` raises a Clot. String = reason. Anything else rendered. A caught Clot = its `.message`.
- `clot { risky } catch e { heal }` catches Clots. `e` is a Clot value. `e.message` = reason.
- Runtime mess (bad types, divide by zero, unbound name, arity, assigning `fix`, bad enum/struct/tuple access) raises a Clot too.
- Catch catches only Clots. Not `return`, not host errors.
- Uncaught Clot = process exits 1. CLI prints `clot: <reason>`.
- No `null` to signal failure. Absence is `nada`; failure is a Clot; optional value is a union `T | Nada`.

## Examples

```rasta
wuk brew(cups) {
    if cups > 3 { bleed "too much for one dread"; }
    "ital brew for " + cups;
}

fix a = clot { brew(2) } catch e { "clot: " + e.message };   // ital brew for 2
fix b = clot { brew(9) } catch e { "clot: " + e.message };   // clot: too much...
fix c = clot { 1 / 0 } catch e { "clot: " + e.message };     // clot: divide by zero
```

`clot`/`catch` is an expression. Its value is the try block value, or the catch block value.

## Dreads

A Clot in any spawn becomes a Clot of the `dread` block, after siblings finish.
No orphan tasks, no swallowed failures. See [dreads.md](dreads.md).

## Bootstrap honesty

One Clot kind: text reason. Clot types / typed effects (`bleed` in type) are **design**
for the HM checker. Runtime today, static tomorrow. Existing code stays.

## Not Clot

- `nada`: a real value, not an error.
- Host exceptions escaping the engine: engine bug, report it. Not yours to catch in Rasta.
