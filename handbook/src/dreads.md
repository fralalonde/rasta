# Structured concurrency with dreads

Rasta's concurrency model is called **dreads**: structured scopes that launch tasks on
[JVM virtual threads](https://openjdk.org/jeps/444) and join every child before the scope
returns. This chapter explains task syntax, joining, panic behavior, snapshots, and
channels and atomics.

## Scopes and tasks

A `dread` scope contains `spawn` blocks:

```rasta
fn job(name) {
    print("dread " + name + " starts");
    print("dread " + name + " done");
}

fn main() {
    dread {
        spawn { job("lookout"); }
        spawn { job("helm"); }
        spawn { job("galley"); }
    }
    print("all dreads joined");
}
```

The syntax rules are strict and deliberate:

- `dread { ... }` contains only `spawn { ... }` blocks. Other statements inside `dread`
  are rejected.
- `spawn { ... }` is valid only inside `dread`. Writing `spawn` at top level or inside a
  function outside a dread scope is a syntax error.
- Every spawn starts on a virtual thread named `dread-N`.
- `dread` joins every child before it returns. This happens even when one child panics.
- A `dread` scope evaluates to `()`.

Spawn blocks are lexically scoped. They can call functions and use values from the
enclosing scope, and their bodies run concurrently with sibling spawns.

## Joining and panics

A panic inside a spawn is delivered to that thread's default panic handler. The structured
scope still waits for every sibling to finish before the panic reaches the caller:

```rasta
dread {
    spawn { panic("one child failed"); }
    spawn { print("sibling still finishes"); }
}
// The sibling prints first, then the panic reaches the caller.
```

The panic carries the child's captured frames and source locations. In a CLI run, the
default handler prints `panic: reason` and the frame list, then exits with status 1.

Expected failures do not panic. Return a union such as `T | Err<E>` from a helper and
handle the value after the scope joins, or send failures over a channel. Keeping panics
for defects and `Err` for recoverable failure makes concurrent error handling explicit.

## Snapshots and explicit sharing

Each spawn receives a snapshot of the lexical bindings visible at the `dread` site.
Assigning an ordinary `mut` binding inside a spawn changes only that spawn's snapshot:

```rasta
mut x = 0;
dread {
    spawn { x = 5; }
}
print(x);   // 0
```

Spawns receive deep-copied lexical frame chains, so a closure created inside a spawn also
sees the snapshot. Closures created before the `dread` that mutate a captured `mut`
binding share that outer binding on the same thread, as described in
[Functions and closures](functions.md). Share immutable values freely; keep mutable state
local to a task.

Explicit `ref T` cells are the exception: they are shared handles that cross thread
boundaries:

```rasta
mut plain = 5;
let shared = ref 0;
dread {
    spawn {
        plain = 7;
        shared.set(42);
    }
}
print(plain);        // 5, spawn changed only its snapshot
print(shared.get()); // 42, the reference cell is shared
```

Reads and writes through a `ref` cell are thread-safe. A read-modify-write sequence across
multiple tasks still needs coordination so the whole sequence is atomic. Use `atomic()`
for counters or a `channel()` handshake around compound state updates.

## Channels and counters

Rasta provides two native concurrency primitives:

- `channel()` creates an unbounded blocking mailbox. `put(value)` and `send(value)` add a
  value; `take()` and `recv()` wait for and remove one. Channel values are `Dynamic`, so
  store a single consistent payload shape or wrap messages in a declared union.
- `atomic(initial)` creates an integer counter. It supports `get()`, `incrementAndGet()`,
  and `addAndGet(delta)`.

```rasta
let inbox = channel();
let count = atomic(0);

dread {
    spawn {
        count.incrementAndGet();
        inbox.put("ready");
    }
    spawn {
        print(inbox.take());   // ready
    }
}
print(count.get());            // 1
```

The native primitives are available ambiently. The `std.sync` module wraps them for
ordinary use:

```rasta
use std.sync.{ newChannel, send, receive, newAtomic, atomicValue, atomicIncrement };

fn main() {
    let channel = newChannel();
    send(channel, "hello");
    print(receive(channel));   // hello

    let counter = newAtomic(0);
    print(atomicIncrement(counter));  // 1
    print(atomicValue(counter));      // 1
}
```

Channels synchronize producers and consumers without shared mutable memory. Atomics are
suited to counters and flags where a single atomic operation is enough. For multi-value
invariants, pass ownership of data through messages.

## Structured concurrency in practice

Structured scopes give every concurrent task a clear parent and lifetime:

- Work cannot outlive the block that started it, so cleanup is straightforward.
- Siblings are always joined, which keeps the lifetime of spawned work visible.
- Panics from a child are delivered after siblings finish, avoiding orphaned tasks.
- Virtual threads are cheap, so creating one task per independent job is practical.

Dreads are scoped concurrency. Long-lived services with mailboxes, lifecycle hooks, and
supervision trees are the planned **local actors and supervision** layer on top of the
same runtime. Bounded or selectable channels, timeouts, and cancellation are also future
additions. The current runtime provides structured spawn-and-join scopes, snapshots,
explicit shared cells, channels, and atomics.

## Summary

- `dread { spawn { ... } }` runs child tasks on virtual threads and joins every child
  before the scope returns.
- Spawns receive snapshots of ordinary bindings; `ref T` cells are shared explicitly.
- Panics in children propagate after siblings finish; expected failures stay in `Err`
  values.
- `channel()`/`atomic()` and `std.sync` support message passing and counters.

Next, [Java interop](java-interop.md) shows how Rasta calls Java code and maps values and
exceptions across the boundary.
