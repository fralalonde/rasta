# Rasta vs Java benchmarks

- Date (UTC): 2026-12-17 03:22:39
- Platform: Linux x86_64
- CPU: AMD Ryzen 7 5800HS with Radeon Graphics
- JVM: java version "25.0.5.1" 2026-11-17 LTS
- JVMCI: enabled (`-XX:+UseJVMCICompiler`)
- Timings: cold = first run in a fresh process; warm = best of 3 timed passes after 1 s warm-up; best of 4 fresh-process tries; lower is better.

## Compute benchmarks

| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |
|---|---|---:|---:|---:|---:|---:|---:|
| `fib` | Integer recursion | 287.4 ms | 43.3 ms | 10.7 ms | 5.4 ms | 27x | 8x |
| `strings` | Text and allocation | 294.8 ms | 26.0 ms | 55.8 ms | 12.0 ms | 5x | 2x |
| `closures` | Closures and higher-order calls | 584.7 ms | 53.3 ms | 19.2 ms | 7.6 ms | 31x | 7x |
| `pattern` | Tagged unions and pattern matching | 522.5 ms | 102.6 ms | 51.8 ms | 13.9 ms | 10x | 7x |

## Dread concurrency benchmarks

| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |
|---|---|---:|---:|---:|---:|---:|---:|
| `dread_spawn` | Dread spawn and join | 70.8 ms | 10.5 ms | 31.8 ms | 0.8 ms | 2x | 13x |
| `dread_message` | Dread message passing | 63.5 ms | 5.3 ms | 16.4 ms | 2.9 ms | 4x | 2x |
| `dread_cluster` | Dread cluster mailboxes | 196.8 ms | 25.8 ms | 77.8 ms | 9.3 ms | 3x | 3x |

## Repeatability

Spread is `(max - min) / best` across the fresh-process tries for each side.

| Benchmark | Rasta cold spread | Rasta warm spread | Java cold spread | Java warm spread |
|---|---:|---:|---:|---:|
| `fib` | 1.2% | 0.9% | 2.2% | 0.1% |
| `strings` | 2.6% | 5.9% | 7.6% | 1.2% |
| `closures` | 4.3% | 2.0% | 30.3% | 8.5% |
| `pattern` | 1.0% | 3.0% | 2.8% | 13.9% |
| `dread_spawn` | 3.3% | 8.6% | 8.1% | 23.4% |
| `dread_message` | 10.1% | 71.5% | 7.6% | 5.1% |
| `dread_cluster` | 3.6% | 36.3% | 9.1% | 5.1% |

## Start latency

Best of the fresh-process tries. Wall time from process launch until the `BENCH_START` marker is read at benchmark entry, before warm-up or compute. It covers the launcher, JVM launch, class loading, Truffle context setup, and script loading/parsing.

| Benchmark | Rasta start | Java start |
|---|---:|---:|
| `fib` | 470 ms | 48 ms |
| `strings` | 464 ms | 46 ms |
| `closures` | 471 ms | 46 ms |
| `pattern` | 468 ms | 46 ms |
| `dread_spawn` | 471 ms | 47 ms |
| `dread_message` | 481 ms | 46 ms |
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
- Dread concurrency benchmarks use Rasta `dread`/`spawn` virtual threads and Java FFI queues/atomics for message passing and cluster mailboxes; Java uses virtual threads with the same queue/atomic workloads.
