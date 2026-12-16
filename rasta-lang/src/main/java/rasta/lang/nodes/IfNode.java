package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaValues;

/** {@code if cond { } else { }} is an expression. Missing else = nada. */
public final class IfNode extends ExprNode {

    @Child
    private ExprNode cond;

    @Child
    private ExprNode thenBranch;

    @Child
    private ExprNode elseBranch;

    public IfNode(ExprNode cond, ExprNode thenBranch, ExprNode elseBranch) {
        this.cond = cond;
        this.thenBranch = thenBranch;
        this.elseBranch = elseBranch;
    }

    @Override
    public Object eval(Env env) {
        if (RastaValues.truthy(cond.eval(env), "if")) {
            return thenBranch.eval(env);
        }
        return elseBranch == null ? RastaValues.NADA : elseBranch.eval(env);
    }
}
