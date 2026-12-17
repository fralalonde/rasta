package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;

/** One child inside a {@code dread} block. */
public final class SpawnNode extends Node {

    private final BlockNode body;

    public SpawnNode(BlockNode body) {
        this.body = body;
    }

    public BlockNode body() {
        return body;
    }
}
