import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/** Rasta benchmark mirror for Java. Same workloads, same sizes. */
public final class Bench {

    private static volatile long blackhole;

    // Benchmark 1: recursive integer arithmetic and function calls.
    private static long fib(int n) {
        return n < 2 ? n : fib(n - 1) + fib(n - 2);
    }

    private static long runFib() {
        return fib(32);
    }

    // Benchmark 2: text concatenation and allocation in a recursive tree.
    private static long treeStrings(int depth, String s) {
        if (depth == 0) {
            return s.length();
        }
        String t = s + "abcd";
        return treeStrings(depth - 1, t) + treeStrings(depth - 1, t) + t.length();
    }

    private static long runStrings() {
        return treeStrings(20, "");
    }

    // Benchmark 3: higher-order closures and indirect calls in a recursive tree.
    @FunctionalInterface
    private interface Fn {
        long apply(long x);
    }

    private static long treeClosures(int depth) {
        if (depth == 0) {
            return 0;
        }
        Fn inc = x -> x + 1;
        Fn twice = x -> inc.apply(inc.apply(x));
        return twice.apply(depth) + treeClosures(depth - 1) + treeClosures(depth - 1);
    }

    private static long runClosures() {
        return treeClosures(22);
    }

    // Benchmark 4: tagged union construction, recursion, and pattern matching.
    private sealed interface Expr permits Lit, Add {
    }

    private record Lit(long value) implements Expr {
    }

    private record Add(Expr left, Expr right) implements Expr {
    }

    private static Expr build(int depth) {
        if (depth == 0) {
            return new Lit(1);
        }
        return new Add(build(depth - 1), build(depth - 1));
    }

    private static long eval(Expr expr) {
        return switch (expr) {
            case Lit lit -> lit.value();
            case Add add -> eval(add.left()) + eval(add.right());
        };
    }

    private static long runPattern() {
        return eval(build(20));
    }

    // Benchmark 5: nested dread scopes spawning virtual-thread leaves and joining.
    private static void spawnTree(int depth, AtomicLong counter) {
        if (depth == 0) {
            counter.incrementAndGet();
            return;
        }
        Thread left = Thread.ofVirtual().start(() -> spawnTree(depth - 1, counter));
        Thread right = Thread.ofVirtual().start(() -> spawnTree(depth - 1, counter));
        try {
            left.join();
            right.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("spawnTree interrupted", e);
        }
    }

    private static long runDreadSpawn() {
        AtomicLong counter = new AtomicLong(0);
        spawnTree(12, counter);
        return counter.get();
    }

    // Benchmark 6: concurrent producers and consumers exchanging messages over a queue.
    private static void produce(LinkedBlockingQueue<Object> queue, int n) {
        try {
            for (int i = n; i > 0; i--) {
                queue.put(i);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("produce interrupted", e);
        }
    }

    private static long consume(LinkedBlockingQueue<Object> queue, int n) {
        long total = 0;
        try {
            for (int i = 0; i < n; i++) {
                total += ((Number) queue.take()).longValue();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("consume interrupted", e);
        }
        return total;
    }

    private static long runDreadMessage() {
        LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();
        LinkedBlockingQueue<Object> results = new LinkedBlockingQueue<>();
        Thread[] threads = new Thread[8];
        for (int i = 0; i < 4; i++) {
            threads[i] = Thread.ofVirtual().start(() -> produce(queue, 4000));
        }
        for (int i = 4; i < 8; i++) {
            threads[i] = Thread.ofVirtual().start(() -> {
                try {
                    results.put(consume(queue, 4000));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("dread message interrupted", e);
                }
            });
        }
        try {
            for (Thread thread : threads) {
                thread.join();
            }
            long total = 0;
            for (int i = 0; i < 4; i++) {
                total += ((Number) results.take()).longValue();
            }
            return total;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("dread message interrupted", e);
        }
    }

    // Benchmark 7: four-node dread cluster routing a message around a mailbox ring.
    private static void nodeLoop(LinkedBlockingQueue<Object> queue,
            LinkedBlockingQueue<Object> nextQueue, LinkedBlockingQueue<Object> resultQueue,
            int roundsLeft, boolean last) {
        try {
            for (int i = 0; i < roundsLeft; i++) {
                long value = ((Number) queue.take()).longValue() + 1;
                if (last && i == roundsLeft - 1) {
                    resultQueue.put(value);
                } else {
                    nextQueue.put(value);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("nodeLoop interrupted", e);
        }
    }

    private static long runDreadCluster() {
        LinkedBlockingQueue<Object> q0 = new LinkedBlockingQueue<>();
        LinkedBlockingQueue<Object> q1 = new LinkedBlockingQueue<>();
        LinkedBlockingQueue<Object> q2 = new LinkedBlockingQueue<>();
        LinkedBlockingQueue<Object> q3 = new LinkedBlockingQueue<>();
        LinkedBlockingQueue<Object> resultQueue = new LinkedBlockingQueue<>();
        try {
            q0.put(0);
            Thread n0 = Thread.ofVirtual().start(() -> nodeLoop(q0, q1, resultQueue, 4000, false));
            Thread n1 = Thread.ofVirtual().start(() -> nodeLoop(q1, q2, resultQueue, 4000, false));
            Thread n2 = Thread.ofVirtual().start(() -> nodeLoop(q2, q3, resultQueue, 4000, false));
            Thread n3 = Thread.ofVirtual().start(() -> nodeLoop(q3, q0, resultQueue, 4000, true));
            n0.join();
            n1.join();
            n2.join();
            n3.join();
            return ((Number) resultQueue.take()).longValue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("dread cluster interrupted", e);
        }
    }

    @FunctionalInterface
    private interface Workload {
        long run();
    }

    private static Workload workload(String name) {
        return switch (name) {
            case "fib" -> Bench::runFib;
            case "strings" -> Bench::runStrings;
            case "closures" -> Bench::runClosures;
            case "pattern" -> Bench::runPattern;
            case "dread_spawn" -> Bench::runDreadSpawn;
            case "dread_message" -> Bench::runDreadMessage;
            case "dread_cluster" -> Bench::runDreadCluster;
            default -> throw new IllegalArgumentException("unknown benchmark: " + name);
        };
    }

    public static void main(String[] args) {
        System.out.println("BENCH_START");
        System.out.flush();
        if (args.length != 1) {
            System.err.println("usage: Bench <fib|strings|closures|pattern|dread_spawn|dread_message|dread_cluster>");
            System.exit(2);
        }
        String name = args[0];
        Workload workload = workload(name);

        long coldStart = System.nanoTime();
        long result = workload.run();
        long cold = System.nanoTime() - coldStart;

        long warmStart = System.nanoTime();
        long sink = 0;
        while (System.nanoTime() - warmStart < 1_000_000_000L) {
            sink ^= workload.run();
        }

        long bestWarm = Long.MAX_VALUE;
        for (int pass = 0; pass < 3; pass++) {
            int reps = 1;
            long elapsed;
            while (true) {
                long start = System.nanoTime();
                for (int i = 0; i < reps; i++) {
                    sink ^= workload.run();
                }
                elapsed = System.nanoTime() - start;
                if (elapsed >= 200_000_000L || reps >= (1 << 20)) {
                    break;
                }
                reps *= 2;
            }
            long perRun = elapsed / reps;
            if (perRun < bestWarm) {
                bestWarm = perRun;
            }
        }
        blackhole = (sink == 0 && result == Long.MIN_VALUE) ? result : sink;
        System.out.println("COLD " + cold);
        System.out.println("WARM " + bestWarm);
        System.out.println("RESULT " + result);
    }
}
