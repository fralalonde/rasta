package rasta.lang;

import com.oracle.truffle.api.interop.TruffleObject;

/** Small truth-pool: unit, display, type names, calls. Blunt helpers. */
public final class RastaValues {

    private RastaValues() {
    }

    /** The unit value, written (). */
    public enum Unit implements TruffleObject {
        UNIT;

        @Override
        public String toString() {
            return "()";
        }
    }

    public static final Object UNIT = Unit.UNIT;

    /** Frame-slot sentinel for a lexically declared name that has not run yet. */
    public static final Object UNBOUND = new Object() {
        @Override
        public String toString() {
            return "<unbound>";
        }
    };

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
        if (value == UNIT) {
            return "()";
        }
        if (value instanceof RastaFunction) {
            return "Fn";
        }
        if (value instanceof RastaErr) {
            return "Err";
        }
        if (value instanceof RastaRef) {
            return "ref";
        }
        if (value instanceof RastaEnumValue e) {
            return e.type().name();
        }
        if (value instanceof RastaEnumType) {
            return "EnumType";
        }
        if (value instanceof RastaUnionValue union) {
            return union.type().name();
        }
        if (value instanceof RastaUnionType) {
            return "UnionType";
        }
        if (value instanceof RastaUnionVariant) {
            return "Variant";
        }
        if (value instanceof RastaReflection) {
            return "Reflection";
        }
        if (value instanceof RastaJavaObject) {
            return "Foreign";
        }
        if (value instanceof RastaJavaClass) {
            return "JavaClass";
        }
        if (value instanceof RastaJavaCallable) {
            return "Fn";
        }
        if (value instanceof RastaTuple) {
            return "Tuple";
        }
        if (value instanceof RastaBitset) {
            return "Bitset";
        }
        if (value instanceof RastaStructValue s) {
            return s.type().name();
        }
        if (value instanceof RastaStructType) {
            return "StructType";
        }
        if (value instanceof RastaBytes) {
            return "Bytes";
        }
        if (value instanceof RastaBytesBuilder) {
            return "BytesBuilder";
        }
        if (value instanceof RastaPath) {
            return "Path";
        }
        if (value instanceof RastaReader) {
            return "Reader";
        }
        if (value instanceof RastaWriter) {
            return "Writer";
        }
        if (value instanceof RastaCommand) {
            return "Command";
        }
        if (value instanceof RastaProcess) {
            return "Process";
        }
        if (value instanceof RastaProcessOutput) {
            return "ProcessOutput";
        }
        if (value instanceof RastaPathIter) {
            return "PathIter";
        }
        if (value instanceof RastaZipWriter) {
            return "ZipWriter";
        }
        if (value instanceof RastaZipReader) {
            return "ZipReader";
        }
        return "unknown";
    }

    public static String display(Object value) {
        if (value == null) {
            return "()";
        }
        if (value instanceof String s) {
            return s;
        }
        if (value instanceof RastaFunction f) {
            return "<fn " + f.name() + ">";
        }
        if (value instanceof RastaJavaCallable c) {
            return "<fn " + c.name() + ">";
        }
        return String.valueOf(value);
    }

    public static boolean truthy(Object value, String context) {
        if (value instanceof Boolean b) {
            return b;
        }
        throw new RastaPanic(context + ": want Bool, got " + typeName(value));
    }

    public static long asInt(Object value, String context) {
        if (value instanceof Long l) {
            return l;
        }
        throw new RastaPanic(context + ": want Int, got " + typeName(value));
    }

    public static double asFloat(Object value, String context) {
        if (value instanceof Double d) {
            return d;
        }
        throw new RastaPanic(context + ": want Float, got " + typeName(value));
    }

    /**
     * Host boundary: Truffle only accepts interop values as a root return.
     * Unit is a TruffleObject marker, so it crosses the edge intact.
     */
    public static Object toInterop(Object value) {
        if (value == null || value == UNIT) {
            return UNIT;
        }
        if (value instanceof Long || value instanceof Double || value instanceof Boolean
                || value instanceof String) {
            return value;
        }
        return display(value);
    }
}
