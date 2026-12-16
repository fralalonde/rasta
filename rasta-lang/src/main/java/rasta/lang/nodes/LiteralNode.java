package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;
import rasta.lang.Env;

@NodeInfo(shortName = "lit")
public final class LiteralNode extends ExprNode {

    private final Object value;

    public LiteralNode(Object value) {
        this.value = value;
    }

    @Override
    public Object eval(Env env) {
        return value;
    }
}
