package rasta.lang.nodes;

/** Structured concurrency syntax. */
public final class DreadNode extends ExprNode {

    private final SpawnNode[] spawns;

    public DreadNode(SpawnNode[] spawns) {
        this.spawns = spawns;
    }

    public SpawnNode[] spawns() {
        return spawns;
    }
}
