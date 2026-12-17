package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;

@NodeInfo(shortName = "var")
public final class VarNode extends ExprNode {

    private final String name;

    public VarNode(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }
}
