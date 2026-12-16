package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaValues;

/** {@code fix x = e;} (fixed) or {@code vary x = e;} (movable). */
public final class VarDeclNode extends ExprNode {

    private final String name;
    private final boolean mutable;

    @Child
    private ExprNode init;

    public VarDeclNode(String name, boolean mutable, ExprNode init) {
        this.name = name;
        this.mutable = mutable;
        this.init = init;
    }

    @Override
    public Object eval(Env env) {
        Object value = init.eval(env);
        env.declare(name, value, mutable);
        return RastaValues.NADA;
    }
}
