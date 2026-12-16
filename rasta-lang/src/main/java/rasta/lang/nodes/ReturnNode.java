package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.ReturnSignal;

/** Early return. Optional: block value is already the return value. */
public final class ReturnNode extends ExprNode {

    @Child
    private ExprNode value;

    public ReturnNode(ExprNode value) {
        this.value = value;
    }

    @Override
    public Object eval(Env env) {
        throw new ReturnSignal(value.eval(env));
    }
}
