package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

public final class UnaryNode extends ExprNode {

    private final String op;

    @Child
    private ExprNode operand;

    public UnaryNode(String op, ExprNode operand) {
        this.op = op;
        this.operand = operand;
    }

    @Override
    public Object eval(Env env) {
        Object v = operand.eval(env);
        if ("!".equals(op)) {
            return !RastaValues.truthy(v, "!");
        }
        if ("-".equals(op)) {
            if (v instanceof Long l) {
                return -l;
            }
            if (v instanceof Double d) {
                return -d;
            }
            throw new RastaPanic("-: want number, got " + RastaValues.typeName(v));
        }
        throw new RastaPanic("unknown unary operator: " + op);
    }
}
