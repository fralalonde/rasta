package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaClot;
import rasta.lang.RastaClotValue;
import rasta.lang.RastaValues;

/** {@code bleed reason}. Raise a Clot. */
public final class BleedNode extends ExprNode {

    @Child
    private ExprNode reason;

    public BleedNode(ExprNode reason) {
        this.reason = reason;
    }

    @Override
    public Object eval(Env env) {
        Object value = reason.eval(env);
        String message;
        if (value instanceof RastaClotValue clot) {
            message = clot.message();
        } else if (value instanceof String s) {
            message = s;
        } else {
            message = RastaValues.display(value);
        }
        throw new RastaClot(message);
    }
}
