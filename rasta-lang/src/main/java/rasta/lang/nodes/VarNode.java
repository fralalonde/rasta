package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;
import rasta.lang.Env;

@NodeInfo(shortName = "var")
public final class VarNode extends ExprNode {

    private final String name;

    public VarNode(String name) {
        this.name = name;
    }

    @Override
    public Object eval(Env env) {
        return env.lookup(name);
    }
}
