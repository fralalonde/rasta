# Rasta vs Java benchmarks

- Date (UTC): 2026-12-18 14:35:34
- Platform: Linux x86_64
- CPU: AMD Ryzen 7 5800HS with Radeon Graphics
- JVM: java version "25.0.5.1" 2026-11-17 LTS
- JVMCI: enabled (`-XX:+UseJVMCICompiler`)
- Timings: cold = first run in a fresh process; warm = best of 3 timed passes after 1 s warm-up; best of 4 fresh-process tries; lower is better.

## Compute benchmarks

| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |
|---|---|---:|---:|---:|---:|---:|---:|
| `fib` | Integer recursion | 289.2 ms | 42.8 ms | 10.3 ms | 5.4 ms | 28x | 8x |
| `strings` | Text and allocation | 285.1 ms | 25.7 ms | 55.2 ms | 11.6 ms | 5x | 2x |
| `closures` | Closures and higher-order calls | 552.6 ms | 51.6 ms | 22.9 ms | 7.5 ms | 24x | 7x |
| `pattern` | Tagged unions and pattern matching | 470.9 ms | 93.6 ms | 50.5 ms | 15.1 ms | 9x | 6x |

## Dread concurrency benchmarks

| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |
|---|---|---:|---:|---:|---:|---:|---:|
| `dread_spawn` | Dread spawn and join | 56.9 ms | 10.2 ms | 32.5 ms | 0.8 ms | 2x | 12x |
| `dread_message` | Dread message passing | 23.4 ms | 3.1 ms | 17.2 ms | 3.1 ms | 1x | 1x |
| `dread_cluster` | Dread cluster mailboxes | 28.7 ms | 2.1 ms | 82.5 ms | 6.8 ms | 0.3x | 0.3x |

## Repeatability

Spread is `(max - min) / best` across the fresh-process tries for each side.

| Benchmark | Rasta cold spread | Rasta warm spread | Java cold spread | Java warm spread |
|---|---:|---:|---:|---:|
| `fib` | 2.8% | 6.5% | 7.1% | 2.0% |
| `strings` | 3.9% | 5.3% | 2.0% | 1.6% |
| `closures` | 3.3% | 1.5% | 10.6% | 0.5% |
| `pattern` | 9.2% | 10.1% | 8.7% | 4.4% |
| `dread_spawn` | 9.5% | 10.3% | 4.2% | 30.0% |
| `dread_message` | 30.4% | 19.4% | 6.7% | 1.5% |
| `dread_cluster` | 15.2% | 6.2% | 3.8% | 42.0% |

## Start latency

Best of the fresh-process tries. Wall time from process launch until the `BENCH_START` marker is read at benchmark entry, before warm-up or compute. It covers the launcher, JVM launch, class loading, Truffle context setup, and script loading/parsing.

| Benchmark | Rasta start | Java start |
|---|---:|---:|
| `fib` | 469 ms | 45 ms |
| `strings` | 463 ms | 46 ms |
| `closures` | 468 ms | 45 ms |
| `pattern` | 462 ms | 45 ms |
| `dread_spawn` | 469 ms | 46 ms |
| `dread_message` | 483 ms | 46 ms |
| `dread_cluster` | 477 ms | 47 ms |

## Workloads

| Benchmark | Workload | Result |
|---|---|---|
| `fib` | Recursive Fibonacci fib(32): arithmetic, branches, function calls. | 2178309 (F(32)) |
| `strings` | Recursive tree of concatenations at depth 20: Text allocation, copying, .len(). | 163577860 (sum of lengths) |
| `closures` | Depth-22 recursion creating closure pairs per node and invoking them indirectly. | 16777190 (tree value) |
| `pattern` | Depth-20 union tree (Lit/Add) constructed then evaluated with match. | 1048576 (expression value) |
| `dread_spawn` | Depth-12 dread tree spawning 4096 virtual-thread leaves and joining every scope. | 4096 (leaf count) |
| `dread_message` | Four producers and four consumers exchange 16000 queue messages (4000 each) through a dread scope. | 32008000 (message sum) |
| `dread_cluster` | Four dread worker nodes route a message 16000 hops around a mailbox ring. | 16000 (routed value) |

## Methodology

- Both languages run the same algorithm, sizes, and deterministic result checks.
- Both sides run on GraalVM with JVMCI and `-XX:+UseJVMCICompiler`; Rasta resolves lexically to Truffle frame slots, uses direct call targets with an inline call cache, Truffle DSL specializations, and the optimizing `truffle-runtime` provider.
- Rasta timing uses `System.nanoTime()` through Java FFI around the workload; cold is the first invocation in a fresh process before any warm-up. Warm-up runs for 1 second (capped at 500 runs), then three timed passes run and the best pass is reported. The harness takes the best of `--tries` fresh-process tries per side.
- Java timing uses `System.nanoTime()` around the workload with the same cold/warm split: one cold invocation, 1 second of warm-up, then three timed passes using repeated loops long enough to measure steady state, reporting the best average per invocation. The harness takes the best of `--tries` fresh-process tries per side.
- Start latency is runner wall time from launching the process to reading the first line (`BENCH_START`) printed at benchmark entry, before warm-up or compute.
- Dread concurrency benchmarks use Rasta `dread`/`spawn` virtual threads with native `channel()` mailboxes and `atomic()` counters; Java uses virtual threads with the same queue/atomic workloads.
