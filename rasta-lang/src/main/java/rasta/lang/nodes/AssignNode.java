package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaValues;

/** {@code x = e;} — only for bindings made with {@code vary}. */
public final class AssignNode extends ExprNode {

    private final String name;

    @Child
    private ExprNode value;

    public AssignNode(String name, ExprNode value) {
        this.name = name;
        this.value = value;
    }

    @Override
    public Object eval(Env env) {
        env.assign(name, value.eval(env));
        return RastaValues.NADA;
    }
}
