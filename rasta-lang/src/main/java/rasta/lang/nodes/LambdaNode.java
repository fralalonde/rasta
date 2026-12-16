package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaFunction;

/** {@code wuk(x) { ... }} as an expression. First-class wuk. */
public final class LambdaNode extends ExprNode {

    private final String[] params;

    @Child
    private BlockNode body;

    public LambdaNode(String[] params, BlockNode body) {
        this.params = params;
        this.body = body;
    }

    @Override
    public Object eval(Env env) {
        return new RastaFunction("lambda", params, body, env);
    }
}
