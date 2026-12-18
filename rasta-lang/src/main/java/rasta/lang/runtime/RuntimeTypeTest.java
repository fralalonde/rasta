package rasta.lang.runtime;

import java.util.List;
import rasta.lang.RastaAtomic;
import rasta.lang.RastaCallable;
import rasta.lang.RastaChannel;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaErr;
import rasta.lang.RastaFunction;
import rasta.lang.RastaJavaCallable;
import rasta.lang.RastaJavaClass;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaReflection;
import rasta.lang.RastaStructType;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionValue;
import rasta.lang.RastaValues;
import rasta.lang.types.TypeSyntax;

/** Runtime tag tests for {@code value is Type}. */
public final class RuntimeTypeTest {

    private RuntimeTypeTest() {
    }

    public static boolean matches(Object value, TypeSyntax syntax) {
        if (syntax instanceof TypeSyntax.Unit) {
            return value == RastaValues.UNIT || value == null;
        }
        if (syntax instanceof TypeSyntax.Union union) {
            for (TypeSyntax member : union.members()) {
                if (matches(value, member)) {
                    return true;
                }
            }
            return false;
        }
        if (syntax instanceof TypeSyntax.Tuple tuple) {
            if (!(value instanceof RastaTuple actual)) {
                return false;
            }
            List<Object> items = actual.items();
            if (items.size() != tuple.items().size()) {
                return false;
            }
            for (int i = 0; i < items.size(); i++) {
                if (!matches(items.get(i), tuple.items().get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (syntax instanceof TypeSyntax.Ref ref) {
            return matches(value, ref.inner());
        }
        if (syntax instanceof TypeSyntax.Function) {
            return value instanceof RastaFunction || value instanceof RastaCallable
                    || value instanceof RastaJavaCallable;
        }
        if (syntax instanceof TypeSyntax.Named named) {
            String name = named.name();
            List<TypeSyntax> args = named.args();
            switch (name) {
                case "Int":
                    return value instanceof Long;
                case "Float":
                    return value instanceof Double;
                case "Bool":
                    return value instanceof Boolean;
                case "Text":
                    return value instanceof String;
                case "Dynamic":
                case "Any":
                    return true;
                case "Never":
                    return false;
                case "Fn":
                    return value instanceof RastaFunction || value instanceof RastaCallable
                            || value instanceof RastaJavaCallable;
                case "Err":
                    if (!(value instanceof RastaErr err)) {
                        return false;
                    }
                    if (args.isEmpty()) {
                        return true;
                    }
                    return args.size() == 1 && matches(err.value(), args.get(0));
                case "Atomic":
                    return value instanceof RastaAtomic;
                case "Channel":
                    return value instanceof RastaChannel;
                case "Reflection":
                    return value instanceof RastaReflection;
                case "JavaClass":
                    return value instanceof RastaJavaClass;
                case "JavaObject":
                case "Foreign":
                    return value instanceof RastaJavaObject;
                default:
                    return matchesNamed(value, name);
            }
        }
        return false;
    }

    private static boolean matchesNamed(Object value, String name) {
        if (value instanceof RastaEnumValue e) {
            return e.type().name().equals(name);
        }
        if (value instanceof RastaUnionValue u) {
            return u.type().name().equals(name);
        }
        if (value instanceof RastaStructValue s) {
            return s.type().name().equals(name);
        }
        if (value instanceof RastaEnumType t) {
            return t.name().equals(name);
        }
        if (value instanceof RastaUnionType t) {
            return t.name().equals(name);
        }
        if (value instanceof RastaStructType t) {
            return t.name().equals(name);
        }
        if (value instanceof RastaJavaObject jo && jo.target() instanceof Throwable throwable) {
            return isThrowableType(throwable.getClass(), name);
        }
        if (name.endsWith("Exception") || name.endsWith("Error") || name.equals("Throwable")) {
            return isThrowableType(value.getClass(), name);
        }
        return false;
    }

    private static boolean isThrowableType(Class<?> type, String name) {
        if (type == null) {
            return false;
        }
        if (type.getName().equals(name) || type.getSimpleName().equals(name)) {
            return true;
        }
        for (Class<?> iface : type.getInterfaces()) {
            if (isThrowableType(iface, name)) {
                return true;
            }
        }
        return isThrowableType(type.getSuperclass(), name);
    }
}
