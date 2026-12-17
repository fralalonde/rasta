package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;

@NodeInfo(shortName = "lit")
public final class LiteralNode extends ExprNode {

    private final Object value;

    public LiteralNode(Object value) {
        this.value = value;
    }

    public Object value() {
        return value;
    }
}
