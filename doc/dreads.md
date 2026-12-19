# Dreads

Threads are Babylon. Rasta runs **dreads**: structured concurrency on JVM virtual threads.
Tasks launch inside `dread`, join before it returns, and panics travel whole.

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
- `dread` **joins all** children before it leaves. Always. Even if one panics.
- `dread` value is `()`.
- `spawn` outside `dread` = syntax error.

## Panics

A panic in a child goes straight to that thread's default panic handler. The structured
scope still joins every sibling before the panic reaches the caller:

```rasta
dread {
    spawn { panic("one child buckled"); }
    spawn { print("sibling still finishes"); }
}
// sibling prints first, then the panic reaches the caller's default handler
```

Expected failures stay values: return `T | Err<E>` from a helper and pass the union
through the dread. See [errors.md](errors.md).

## Isolation, blunt

Each spawn gets a **snapshot** of the enclosing bindings. Assigning `mut x` in a spawn
does not change parent `x`. Dreads communicate by values, not shared mutable spray.

```rasta
mut x = 0;
dread { spawn { x = 5; } }
x   // still 0
```

Each spawn receives a deep-copied lexical frame chain, so a closure created inside a
spawn also sees the snapshot. Closures created before a dread that mutate a captured
`mut` still share that outer binding; share immutable values and keep mutable state per
task. Explicit `ref T` cells cross snapshots as shared handles: writes through
`cell.set(...)` in a spawn are visible to the parent and siblings. `RastaRef` get/set are
thread-safe, while read-modify-write sequences across tasks should use `atomic()` or a
channel handshake. Native `channel()` mailboxes and `atomic(initial)` counters use
dedicated runtime types, so message passing and cluster protocols run with direct calls.

## Why structured

Every scope owns its children. Structured scope does the join; virtual threads are cheap;
panic unwinds in a straight line to the thread's default handler.

## Channels and counters

```rasta
let inbox = channel();
let count = atomic(0);
dread {
    spawn { count.incrementAndGet(); inbox.put("ready"); }
    spawn { print(inbox.take()); }
}
print(count.get());
```

Channels block on `put`/`send` and `take`/`recv`; counters expose `get`,
`incrementAndGet`, and `addAndGet`.

## Planned

- channel capacity and close semantics
- typed dread handles / scoped tasks beyond spawn-and-join
- cancellation that still joins
- deterministic `jah test` hooks for dread order
