package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaClot;
import rasta.lang.RastaClotValue;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaStructType;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaValues;

/** Fields: Clot.message, Text.length, Enum.Variant, Struct.field, Tuple.0. */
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
        if (value instanceof RastaEnumType enumType) {
            int idx = enumType.indexOf(field);
            if (idx >= 0) {
                return enumType.variant(idx);
            }
            throw new RastaClot("enum " + enumType.name() + " has no variant " + field);
        }
        if (value instanceof RastaStructValue struct) {
            if (struct.hasField(field)) {
                return struct.get(field);
            }
            throw new RastaClot("struct " + struct.type().name() + " has no field ." + field);
        }
        if (value instanceof RastaTuple tuple) {
            try {
                int idx = Integer.parseInt(field);
                if (idx >= 0 && idx < tuple.items().size()) {
                    return tuple.items().get(idx);
                }
            } catch (NumberFormatException ignored) {
                // fall through to blunt error
            }
            throw new RastaClot("tuple has no index ." + field
                    + " (size " + tuple.items().size() + ")");
        }
        throw new RastaClot("no field ." + field + " on " + RastaValues.typeName(value));
    }
}
