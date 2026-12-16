package rasta.lang;

import com.oracle.truffle.api.interop.TruffleObject;
import java.util.List;

/** Small truth-pool: Nada, display, type names, calls. Blunt helpers. */
public final class RastaValues {

    private RastaValues() {
    }

    /** The absence value. Not null. Null is banned in Rasta. */
    public enum Nada implements TruffleObject {
        NADA;

        @Override
        public String toString() {
            return "nada";
        }
    }

    public static final Object NADA = Nada.NADA;

    public static String typeName(Object value) {
        if (value instanceof Long) {
            return "Int";
        }
        if (value instanceof Double) {
            return "Float";
        }
        if (value instanceof Boolean) {
            return "Bool";
        }
        if (value instanceof String) {
            return "Text";
        }
        if (value == NADA) {
            return "Nada";
        }
        if (value instanceof RastaFunction) {
            return "Wuk";
        }
        if (value instanceof RastaClotValue) {
            return "Clot";
        }
        if (value instanceof RastaEnumValue e) {
            return e.type().name();
        }
        if (value instanceof RastaEnumType) {
            return "EnumType";
        }
        if (value instanceof RastaTuple) {
            return "Tuple";
        }
        if (value instanceof RastaStructValue s) {
            return s.type().name();
        }
        if (value instanceof RastaStructType) {
            return "StructType";
        }
        return "unknown";
    }

    public static String display(Object value) {
        if (value == null) {
            return "nada";
        }
        if (value instanceof String s) {
            return s;
        }
        if (value instanceof RastaFunction f) {
            return "<wuk " + f.name() + ">";
        }
        return String.valueOf(value);
    }

    public static boolean truthy(Object value, String context) {
        if (value instanceof Boolean b) {
            return b;
        }
        throw new RastaClot(context + ": want Bool, got " + typeName(value));
    }

    public static long asInt(Object value, String context) {
        if (value instanceof Long l) {
            return l;
        }
        throw new RastaClot(context + ": want Int, got " + typeName(value));
    }

    public static double asFloat(Object value, String context) {
        if (value instanceof Double d) {
            return d;
        }
        throw new RastaClot(context + ": want Float, got " + typeName(value));
    }

    public static Object call(Object callee, List<Object> args, Env env) {
        if (callee instanceof RastaFunction fn) {
            return fn.call(args, env);
        }
        throw new RastaClot("not a wuk: " + display(callee));
    }

    /**
     * Host boundary: Truffle only accepts interop values as a root return.
     * Nada is a TruffleObject marker, so it crosses the edge without becoming null.
     */
    public static Object toInterop(Object value) {
        if (value == null || value == NADA) {
            return NADA;
        }
        if (value instanceof Long || value instanceof Double || value instanceof Boolean
                || value instanceof String) {
            return value;
        }
        return display(value);
    }
}
