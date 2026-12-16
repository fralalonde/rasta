package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;

/** One child inside a {@code dread} block. Executed on a virtual thread. */
public final class SpawnNode extends Node {

    @Child
    private BlockNode body;

    public SpawnNode(BlockNode body) {
        this.body = body;
    }

    public Object eval(Env env) {
        return body.evalScoped(env);
    }
}
