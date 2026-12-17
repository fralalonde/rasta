package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/** Structured concurrency with per-spawn lexical frame snapshots. */
public final class DreadNode extends RastaNode {

    @Children
    private final SpawnNode[] spawns;

    public DreadNode(SpawnNode[] spawns) {
        this.spawns = spawns;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        int count = spawns.length;
        if (count == 0) {
            return RastaValues.UNIT;
        }
        Throwable[] failures = new Throwable[count];
        Thread[] threads = new Thread[count];
        for (int i = 0; i < count; i++) {
            VirtualFrame snapshot = FrameSnapshot.snapshot(frame);
            SpawnNode spawn = spawns[i];
            int index = i;
            threads[i] = Thread.ofVirtual().name("dread-" + i).start(() -> {
                try {
                    spawn.execute(snapshot);
                } catch (Throwable failure) {
                    failures[index] = failure;
                }
            });
        }
        boolean interrupted = false;
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
            throw new RastaPanic("dread interrupted");
        }
        for (Throwable failure : failures) {
            if (failure == null) {
                continue;
            }
            if (failure instanceof RastaPanic panic) {
                throw panic;
            }
            if (failure instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new RastaPanic("dread failed: " + failure);
        }
        return RastaValues.UNIT;
    }
}
