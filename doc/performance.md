# Performance tracker

## Windows experiment (2026-12-17)

The existing suite was run on Windows AMD64 with GraalVM 25.0.5.1, four fresh
processes per workload. Reusing the three bound methods on each native atomic
cell removes a callable allocation from each subsequent method lookup. A repeated
baseline versus the candidate gave best warm times of 39.0 vs 38.0 ms for
`dread_spawn`, 14.7 vs 15.3 ms for `dread_message`, and 93.9 vs 114.1 ms for
`dread_cluster`. Within-run spreads ranged from 17.6% to 62.4%, so these runs
do not establish an end-to-end speedup or regression. Creating an atomic cell
now allocates the three callables up front; this favors repeated method lookups.

A compilation-final union constructor cache with a branch profile measured
244.6 ms for `pattern`, versus a 134.7 ms baseline, and was discarded. A bulk
Truffle frame-copy prototype measured 59.8 ms for `dread_spawn`, versus a
49.1 ms baseline, and was also discarded. Both comparisons are noisy and the
candidate run included both prototypes.

What is fast, what is slow, and what was tried. Measurements come from
[`bench/results.md`](../bench/results.md), run on GraalVM 25.0.5.1 with
`-XX:+UseJVMCICompiler`, best of four fresh-process tries, cold and warm separated.

## Latest comparison (2026-12-18)

Measured from `bench/results.md`, GraalVM 25.0.5.1 with `-XX:+UseJVMCICompiler`,
best of four fresh-process tries per side:

| Benchmark | Class | Rasta warm | Java warm | Warm Rasta/Java | Rasta cold | Java cold |
|---|---|---:|---:|---:|---:|---:|
| `fib` | Integer recursion | 42.8 ms | 5.4 ms | 8x | 289.2 ms | 10.3 ms |
| `strings` | Text + allocation | 25.7 ms | 11.6 ms | 2x | 285.1 ms | 55.2 ms |
| `closures` | Higher-order calls | 51.6 ms | 7.5 ms | 7x | 552.6 ms | 22.9 ms |
| `pattern` | Unions + matching | 93.6 ms | 15.1 ms | 6x | 470.9 ms | 50.5 ms |
| `dread_spawn` | Spawn + join | 10.2 ms | 0.8 ms | 12x | 56.9 ms | 32.5 ms |
| `dread_message` | Message passing | 3.1 ms | 3.1 ms | 1x | 23.4 ms | 17.2 ms |
| `dread_cluster` | Mailbox ring | 2.1 ms | 6.8 ms | 0.3x | 28.7 ms | 82.5 ms |

Compared with the v0.0.5 run, warm `dread_cluster` moved from 19.4 ms to 2.1 ms
(cold 135.9 ms to 28.7 ms), warm `dread_message` held at 3.1 ms while cold moved
from 45.3 ms to 23.4 ms, and compute warm times stayed within their previous spread:
`fib` 42.8 ms, `strings` 25.7 ms, `closures` 51.6 ms, `pattern` 93.6 ms. `dread_spawn`
stays at about 10 ms; spawning virtual threads and running frame snapshots remains its
dominant cost. Fresh-process start latency is about 463-483 ms after adding the static
type checker to the compile pass.

## Tracked items

### 1. Union construction and pattern dispatch — partial

Done:
- `PathPattern` caches the resolved variant and owning union type. A same-type variant
  mismatch now returns false after one identity check instead of repeating type/variant
  string comparisons for every non-matching arm.
- Duplicate pattern bindings are detected at compile time. Bindings write straight into
  frame slots after the compiled duplicate check.
- Pattern arms still try in order, with guards and binding side effects preserved.

Tried and kept out:
- Direct `UnionConstructNode` replacing the `FieldNode + CallNode` constructor path.
- `UnionMatchNode` with an ordinal dispatch table.
- Both prototypes passed tests and deterministic results, but regressed `pattern`
  warm time (for example 100 ms -> 180-260 ms) because the larger custom node bodies
  blocked the partial-evaluation inlining that the smaller existing node chain gets.
- The existing union constructor path remains: cached constructor `RastaFunction`, direct
  call target cache, argument node specialization.

Next:
- Revisit a decision tree only with a Truffle DSL/generated small-node layout, or after a
  static type pass proves the subject type and lowers directly to ordinal switches.
- Keep union values compact: one payload inline, two payloads inline, arrays only for
  three or more; avoid payload lists on the match path.

### 2. Closure capture — investigated, current frame model kept

Done:
- Non-capturing closures reuse a singleton `RastaFunction`.
- Closure capture is marked transitively: inner closures referencing bindings two or more
  frames out mark every intermediate frame as capturing its parent.
- Functions without early `return` skip the `ReturnSignal` handler (shared with item 5).

Tried and kept out:
- Compact immutable capture copied only captured immutable bindings into a fresh
  materialized frame and left mutable/late-bound frames shared.
- A lightweight custom `MaterializedFrame` (`CompactFrame`) with direct captured values
  was also tested to avoid `FrameWithoutBoxing` array setup.
- Both passed tests, including nested `make(1)(1)(2)` and mutable-capture regressions, but
  `closures` regressed from about 50 ms to about 180-205 ms. The Truffle frame that
  `materialize()` returns virtualizes better under partial evaluation than a separately
  allocated capture object.

Next:
- Capture individual immutable values into closure fields only when a static pass can
  lower variable reads to those fields, or move captured values into explicit `ref`/cell
  storage. Keep mutable captures on shared frame slots until then.
- Bytecode lowering removes the frame-materialization question entirely.

### 3. Java FFI and native concurrency runtime — landed

Done:
- `RastaJavaCallable` caches the last resolved overload by argument signature and calls
  through a prebuilt `MethodHandle` when available.
- Argument conversion fills one converted array directly, avoiding per-overload
  `Conversion[]` and intermediate value arrays on cache hits.
- Caller-sensitive methods such as `Class.forName` stay on reflection with the same
  checked-exception/`Err` behavior.
- Native `channel()` (`RastaChannel`) provides blocking `put`/`send` and `take`/`recv`.
  `take` checks `ConcurrentLinkedQueue` directly, then spins with `Thread.onSpinWait`
  for up to 2048 iterations before parking on a monitor; `put` offers directly and
  notifies. This keeps a busy mailbox ring in userspace.
- Native `atomic(initial)` (`RastaAtomic`) provides `get`, `incrementAndGet`, and
  `addAndGet`.
- `FieldNode` resolves channel and atomic methods directly, bypassing Java reflection.
- `DreadNode` snapshots use a per-frame copy plan. Frames with mutable bindings,
  spawn-local declarations, or pattern-binding writes are copied; immutable frames are
  materialized and shared read-only. Sibling spawns reuse one snapshot when the plan has
  no copies. Pattern writes inside spawn bodies now mark the frame mutable as well.
- The dread benchmarks use native channels and counters, with loop-based producers and
  consumers so steady state measures channel traffic instead of recursion.

Measured result: `dread_message` warm is 3.1 ms, matching Java's 3.1 ms, with cold
23.4 ms vs 45.3 ms before. `dread_cluster` warm moved from 19.4 ms to 2.1 ms and cold
from 135.9 ms to 28.7 ms. `dread_spawn` holds at 10.2 ms, where virtual-thread startup
and join overhead dominate the shared immutable snapshots.

Next:
- Add bounded channels, close semantics, and a mailbox abstraction in the runtime.
- Add native `select`/cluster routing once channel element types are available.
- Revisit spawn overhead through lighter task submission or batching if the workload
  profile shifts away from per-leaf virtual threads.

### 4. Static type information or bytecode backend — partial

Done:
- The Hindley-Milner checker in `rasta.lang.types.TypeChecker` runs before evaluation and
  in `rastac check`, `jah check`, and LSP diagnostics. It covers inference, let
  polymorphism, numeric promotion, annotations, unions, `is` narrowing, patterns, and
  located expected/got diagnostics.
- The compiler records per-function early-return flow (`hasReturn`) and uses it to choose
  whether a function needs the `ReturnSignal` handler.
- Pattern nodes carry static resolved variant/type identity for the fast mismatch path.
- Function/lambda call targets, direct call caches, and arity checks are already compiled
  per function body.

Open:
- Static information is not yet fed back into lowered nodes to remove runtime checks,
  unbox frame slots, or monomorphize operators; the checker runs once at compile time,
  keeps warm benchmark paths unchanged, and adds roughly 30 ms to fresh-process start
  latency while its classes load.
- A JVM bytecode backend for `rastac` is still roadmap; it would lower unboxed locals,
  direct invokes, sealed-interface union tags, and exhaustive pattern switches.
- Static types are the prerequisite for monomorphizing operators, eliminating dynamic
  frame-slot kinds, and making unboxed function calls reliable without type feedback.

### 5. Loops, early return, and TCO — partial

Done:
- Added `while cond { ... }` syntax, parser AST, `WhileNode` execution, tests, LSP
  keyword/hover support, and grammar/docs updates. Loops run in the current frame, so
  `mut` counters and accumulators stay in frame slots without recursive frames.
- Functions without early `return` skip the `ReturnSignal` try/catch handler entirely.

Open:
- Tail-call elimination for recursive functions. Recursion remains the main structural
  limit for deep loops and stack depth; large recursive workloads still need explicit
  iteration or batching.
- Loop `break`/`continue`, iterator syntax, and loop unrolling/lowering for the future
  bytecode backend.

## Cross-cutting bottlenecks to revisit

1. **Recursive function calls and boxed `Object[]` argument arrays.** Warm `fib` and
   `closures` still spend most samples around `OptimizedCallTarget.doInvoke` and frame
   creation. Bytecode lowering or arity-specialized calls are the realistic fixes.
2. **Cold start.** Fresh-process cold times include JVMCI/Truffle warm-up and context
   setup. Start latency is about 430 ms for benchmark runs, versus about 44 ms for Java.
   Native executables are the fast CLI path: on the development host native `rasta`/`jah`
   process startup measured 3-4 ms (`rasta hello.rasta`, `jah version`) versus roughly
   0.4-0.55 s through the JVM launcher. Release archives and `scripts/install-dev.sh` ship
   native `rasta`, `jah`, `rastac`, and `rasta-lsp`; `bin/rasta` prefers the native
   executable for millisecond startup. Longer-running programs still use JVMCI when
   launched through the JVM fallback.
3. **Dread spawn cost.** Immutable snapshots are shared; mutable frames still copy per
   spawn, and virtual-thread creation/join dominates `dread_spawn` warm time.
4. **Frame slots are dynamically typed.** `VarNode` checks slot kinds and boxes/unboxes
   at generic boundaries. The type checker now runs before lowering; feeding those local
   types into slot/kinds and operators is the next step.
5. **Method binding and field dispatch.** Generic postfix calls still allocate or bind
   dynamically when a static field/method is unavailable; call-site caches for
   `RastaBoundMethod` target this without breaking first-class functions.

## Benchmark methodology notes

- Workload sizes are intentionally large enough to expose steady-state costs: `fib(32)`,
  depth-20 strings and unions, depth-22 closure trees, 4096 dread leaves, 16000 channel
  messages, and 16000 mailbox hops.
- Both sides run identical algorithms and deterministic result checks; the harness reports
  cold and warm separately, repeatability spread, start latency, and best-of-four results.
- When adding an optimization, run the benchmark before and after and record regressions
  here. Several PE-sensitive prototypes above were kept out based on those measurements.
