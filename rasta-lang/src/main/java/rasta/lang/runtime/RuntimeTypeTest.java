package rasta.lang.runtime;

import java.util.List;
import rasta.lang.RastaAtomic;
import rasta.lang.RastaBitset;
import rasta.lang.RastaBytes;
import rasta.lang.RastaBytesBuilder;
import rasta.lang.RastaCommand;
import rasta.lang.RastaPath;
import rasta.lang.RastaPathIter;
import rasta.lang.RastaProcess;
import rasta.lang.RastaProcessOutput;
import rasta.lang.RastaReader;
import rasta.lang.RastaWriter;
import rasta.lang.RastaZipReader;
import rasta.lang.RastaZipWriter;
import rasta.lang.RastaCallable;
import rasta.lang.RastaChannel;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaErr;
import rasta.lang.RastaFunction;
import rasta.lang.RastaJavaCallable;
import rasta.lang.RastaJavaClass;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaRef;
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
        return matches(value, syntax, null);
    }

    public static boolean matches(Object value, TypeSyntax syntax, RastaTraitRegistry registry) {
        if (syntax instanceof TypeSyntax.Unit) {
            return value == RastaValues.UNIT || value == null;
        }
        if (syntax instanceof TypeSyntax.Union union) {
            for (TypeSyntax member : union.members()) {
                if (matches(value, member, registry)) {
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
                if (!matches(items.get(i), tuple.items().get(i), registry)) {
                    return false;
                }
            }
            return true;
        }
        if (syntax instanceof TypeSyntax.Ref ref) {
            return value instanceof RastaRef cell
                    && matches(cell.get(), ref.inner(), registry);
        }
        if (syntax instanceof TypeSyntax.Function) {
            return value instanceof RastaFunction || value instanceof RastaCallable
                    || value instanceof RastaJavaCallable;
        }
        if (syntax instanceof TypeSyntax.Bitset bitset) {
            if (!(value instanceof RastaBitset actual)) {
                return false;
            }
            RastaBitset.Domain domain = actual.domain();
            if (bitset.range()) {
                return !domain.enumDomain() && domain.min() == bitset.min()
                        && domain.max() == bitset.max();
            }
            return bitset.enumDomain() instanceof TypeSyntax.Named named
                    && domain.enumDomain() && domain.enumName().equals(named.name());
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
                    return args.size() == 1 && matches(err.value(), args.get(0), registry);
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
                case "Bytes":
                    return value instanceof RastaBytes;
                case "BytesBuilder":
                    return value instanceof RastaBytesBuilder;
                case "Path":
                    return value instanceof RastaPath;
                case "Reader":
                    return value instanceof RastaReader;
                case "Writer":
                    return value instanceof RastaWriter;
                case "Command":
                    return value instanceof RastaCommand;
                case "Process":
                    return value instanceof RastaProcess;
                case "ProcessOutput":
                    return value instanceof RastaProcessOutput;
                case "PathIter":
                    return value instanceof RastaPathIter;
                case "ZipWriter":
                    return value instanceof RastaZipWriter;
                case "ZipReader":
                    return value instanceof RastaZipReader;
                default:
                    return matchesNamed(value, name, registry);
            }
        }
        return false;
    }

    private static boolean matchesNamed(Object value, String name, RastaTraitRegistry registry) {
        if (value instanceof RastaEnumValue e && e.type().name().equals(name)) {
            return true;
        }
        if (value instanceof RastaUnionValue u && u.type().name().equals(name)) {
            return true;
        }
        if (value instanceof RastaStructValue s && s.type().name().equals(name)) {
            return true;
        }
        if (value instanceof RastaEnumType t && t.name().equals(name)) {
            return true;
        }
        if (value instanceof RastaUnionType t && t.name().equals(name)) {
            return true;
        }
        if (value instanceof RastaStructType t && t.name().equals(name)) {
            return true;
        }
        if (value instanceof RastaJavaObject jo && jo.target() instanceof Throwable throwable
                && isThrowableType(throwable.getClass(), name)) {
            return true;
        }
        if (name.endsWith("Exception") || name.endsWith("Error") || name.equals("Throwable")) {
            if (isThrowableType(value.getClass(), name)) {
                return true;
            }
        }
        if (registry != null && registry.implementsTrait(RastaValues.typeName(value), name)) {
            return true;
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
