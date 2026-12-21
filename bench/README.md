# Benchmarks

Rasta vs Java comparison on compute and dread concurrency workloads. Code for each
language lives under `bench/rasta/` and `bench/java/Bench.java`. `bench/run_bench.rasta`
verifies identical deterministic results, measures cold and warm timings separately, and
prints a Markdown report.

## Run

Build the toolchain once with GraalVM installed through `rsdk`, then run the comparison:

```sh
rsdk install java 25.0.5.1-graal
rsdk default java 25.0.5.1-graal
mvn -q package
bin/rasta bench/run_bench.rasta --output bench/results.md
```

Options:

```sh
bin/rasta bench/run_bench.rasta --tries 4
bin/rasta bench/run_bench.rasta --bench fib --bench pattern
bin/rasta bench/run_bench.rasta --bench dread_spawn --bench dread_message --bench dread_cluster
bin/rasta bench/run_bench.rasta --output bench/results.md
```

The script resolves GraalVM from `RASTA_BENCH_JAVA`, `GRAALVM_HOME`, the Java selected
by `rsdk`, `JAVA_HOME`, or `java` on `PATH`. It requires GraalVM/JVMCI and runs both
sides with `-XX:+UseJVMCICompiler`. Rasta uses the optimizing `truffle-runtime` provider
and `bin/jah` with `RASTA_USE_JVM=1`, so the JVM benchmark path stays on GraalVM/JVMCI
instead of taking the local native launcher shortcut.
On Windows the runner resolves `java.exe`/`javac.exe` and invokes `jah.jar` with the
same JVM flags directly, since `bin/jah` is a POSIX shell script. It prints a progress
summary to stderr after each benchmark finishes.

## Benchmarks

| Name | Kind | Operation class | Workload | Rasta | Java |
|---|---|---|---|---|---|
| `fib` | compute | Integer recursion | `fib(32)` | `bench/rasta/fib.rasta` | `Bench.fib` |
| `strings` | compute | Text and allocation | depth-20 recursive `s + "abcd"` tree | `bench/rasta/strings.rasta` | `Bench.treeStrings` |
| `closures` | compute | Higher-order closures | depth-22 tree creating closure pairs per node | `bench/rasta/closures.rasta` | `Bench.treeClosures` |
| `pattern` | compute | Tagged unions + matching | depth-20 `Lit`/`Add` union tree build and eval | `bench/rasta/pattern.rasta` | `Bench.runPattern` |
| `dread_spawn` | dread | Spawn and join | depth-12 dread tree spawning 4096 virtual-thread leaves | `bench/rasta/dread_spawn.rasta` | `Bench.runDreadSpawn` |
| `dread_message` | dread | Message passing | four producers and four consumers exchange 16000 queue messages (4000 each) | `bench/rasta/dread_message.rasta` | `Bench.runDreadMessage` |
| `dread_cluster` | dread | Cluster mailboxes | four dread worker nodes route a message 16000 hops around a mailbox ring | `bench/rasta/dread_cluster.rasta` | `Bench.runDreadCluster` |

Each benchmark process prints:

```text
BENCH_START
COLD <nanoseconds>
WARM <nanoseconds>
RESULT <deterministic value>
```

The runner compares results across languages before reporting timings.

## Timing model

- **Cold**: the first invocation in a fresh process after the `BENCH_START` marker, with
  no warm-up. This captures interpreter/class-loading/first-compilation costs.
- **Warm**: a 1 second warm-up (capped at 500 runs) runs the same workload, then three
  timed passes run and the best pass is reported. Java repeats the workload in a loop
  long enough to measure steady state (about 200 ms per pass) and reports the best
  average per invocation.
- **Reported numbers**: the harness runs each side in fresh processes and takes the best
  of `--tries` fresh-process tries (default 4) for cold and warm separately. The spread
  table shows `(max - min) / best` across tries.
- **Start latency**: wall time from process launch until the `BENCH_START` marker is read
  at benchmark entry, before warm-up or compute. It covers launcher startup, JVM launch,
  class loading, Truffle context setup, and script loading/parsing.
- **Comparison**: Rasta/Java ratios use the best cold times and the best warm times
  separately.

## Concurrency workloads

Rasta dreads are structured virtual-thread tasks with per-spawn frame snapshots. Message
passing and cluster mailboxes use native Rasta `channel()` mailboxes and `atomic()`
counters; the Java side mirrors the same protocol with `LinkedBlockingQueue` and
`AtomicLong` on virtual threads. Both sides use the same buffer behavior, message counts,
worker counts, and deterministic result checks.

## Reading the numbers

Rasta runs through GraalVM/JVMCI with the optimizing Truffle runtime. Lexical bindings
resolve to Truffle frame slots, direct call targets use an inline call cache, and
arithmetic, calls, closures, pattern matching, and control flow use Truffle DSL
specializations with unboxed primitive paths. Warm numbers therefore reflect Graal
partial evaluation of the hot roots; cold numbers show the first-run interpreter path
before compilation settles.

Results from the latest run are in [results.md](results.md).
