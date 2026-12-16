package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaFunction;
import rasta.lang.RastaValues;

/** {@code wuk name(params) { body }}. Immutable binding, closure over enclosing env. */
public final class FunctionDeclNode extends ExprNode {

    private final String name;
    private final String[] params;

    @Child
    private BlockNode body;

    public FunctionDeclNode(String name, String[] params, BlockNode body) {
        this.name = name;
        this.params = params;
        this.body = body;
    }

    @Override
    public Object eval(Env env) {
        RastaFunction fn = new RastaFunction(name, params, body, env);
        env.declare(name, fn, false);
        return RastaValues.NADA;
    }
}
