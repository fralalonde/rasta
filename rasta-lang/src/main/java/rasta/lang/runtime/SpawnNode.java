package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node;

/** One compiled child inside a {@code dread} block. */
public final class SpawnNode extends Node {

    @Child
    private RastaNode body;

    public SpawnNode(RastaNode body) {
        this.body = body;
    }

    public Object execute(VirtualFrame frame) {
        return body.execute(frame);
    }
}
