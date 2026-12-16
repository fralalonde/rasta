package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import rasta.lang.Env;
import rasta.lang.RastaClot;
import rasta.lang.RastaValues;

/**
 * Structured concurrency. All spawns launch on virtual threads, all must finish
 * before the dread leaves. A Clot in any child becomes a Clot of the dread.
 * No async. No await. No leaked tasks.
 */
public final class DreadNode extends ExprNode {

    @Children
    private SpawnNode[] spawns;

    public DreadNode(SpawnNode[] spawns) {
        this.spawns = spawns;
    }

    @Override
    public Object eval(Env env) {
        if (spawns.length == 0) {
            return RastaValues.NADA;
        }
        ExecutorService crew = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("dread-", 0).factory());
        try (crew) {
            List<Future<Object>> futures = new ArrayList<>(spawns.length);
            for (SpawnNode spawn : spawns) {
                Env snapshot = env.snapshot();
                futures.add(crew.submit(() -> spawn.eval(snapshot)));
            }
            for (Future<Object> future : futures) {
                try {
                    future.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RastaClot("dread interrupted");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof RastaClot clot) {
                        throw clot;
                    }
                    if (cause instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    throw new RastaClot("dread failed: " + cause);
                }
            }
        }
        return RastaValues.NADA;
    }
}
