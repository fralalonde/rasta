# Dreads

Threads are Babylon. Rasta runs **dreads**: structured concurrency on JVM virtual threads.
No async. No await. No fire-and-forget. No leaked tasks.

## Syntax

```rasta
dread {
    spawn { job("lookout"); }
    spawn { job("helm"); }
    spawn { job("galley"); }
}
print("all joined");
```

- `dread { ... }` holds `spawn { ... }` blocks only. Nothing else. Blunt.
- Every `spawn` starts on a virtual thread (named `dread-N`).
- `dread` **joins all** children before it leaves. Always. Even if one fails.
- `dread` value is `nada`.
- `spawn` outside `dread` = syntax error.

## Failure

If any spawn raises a Clot:

1. Siblings still run to completion (structured, not abandoned).
2. Dread raises that Clot to its caller.
3. Caller can heal with `clot { dread { ... } } catch e { ... }`.

```rasta
clot {
    dread {
        spawn { bleed "one child buckled"; }
        spawn { print("sibling still finishes"); }
    }
} catch e {
    print("healed: " + e.message);
}
```

Output: sibling finishes, then heal prints. No silent loss.

## Isolation, blunt

Each spawn gets a **snapshot** of the enclosing bindings. Assigning `vary x` in a spawn
does not change parent `x`. Dreads communicate by values, not shared mutable spray.

```rasta
vary x = 0;
dread { spawn { x = 5; } }
x   // still 0
```

Caveat, v0: functions capture their original env; a closure that mutates an outer `vary`
still mutates that env from any dread. Don't share mutable state across dreads. Real
message passing / channels come with the concurrency stdlib. One love, no races.

## Why no async

Async/await splits every function into colored pieces. Dreads don't. Structured scope
does the join; virtual threads are cheap; Clots propagate in a straight line.

## Planned

- typed dread handles / scoped tasks beyond fire-and-join
- channels (mailbox, no shared `vary`)
- cancellation that still joins
- deterministic `jah test` hooks for dread order
