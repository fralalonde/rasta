package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Children;
import com.oracle.truffle.api.nodes.NodeInfo;
import rasta.lang.Env;
import rasta.lang.RastaValues;

/** Sequence of statements. Value = last statement's value. Own scope when entered normally. */
@NodeInfo(shortName = "block")
public final class BlockNode extends ExprNode {

    @Children
    private ExprNode[] statements;

    public BlockNode(ExprNode[] statements) {
        this.statements = statements;
    }

    @Override
    public Object eval(Env env) {
        return evalScoped(env);
    }

    public Object evalScoped(Env parent) {
        return evalIn(parent.child());
    }

    /** Evaluate in the given env without opening another scope. Used for bodies. */
    public Object evalIn(Env env) {
        Object last = RastaValues.NADA;
        for (ExprNode statement : statements) {
            last = statement.eval(env);
        }
        return last;
    }
}
