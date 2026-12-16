package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaClot;
import rasta.lang.RastaClotValue;
import rasta.lang.RastaValues;

/** Only two fields for now: Clot.message and Text.length. */
public final class FieldNode extends ExprNode {

    private final String field;

    @Child
    private ExprNode base;

    public FieldNode(ExprNode base, String field) {
        this.base = base;
        this.field = field;
    }

    @Override
    public Object eval(Env env) {
        Object value = base.eval(env);
        if (value instanceof RastaClotValue clot && "message".equals(field)) {
            return clot.message();
        }
        if (value instanceof String text && "length".equals(field)) {
            return (long) text.length();
        }
        throw new RastaClot("no field ." + field + " on " + RastaValues.typeName(value));
    }
}
