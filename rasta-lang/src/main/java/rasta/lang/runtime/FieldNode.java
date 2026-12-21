package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.JavaFfi;
import rasta.lang.RastaAtomic;
import rasta.lang.RastaBytes;
import rasta.lang.RastaHostObject;
import rasta.lang.RastaChannel;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaErr;
import rasta.lang.RastaFunction;
import rasta.lang.RastaJavaClass;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaPanic;
import rasta.lang.RastaRef;
import rasta.lang.RastaReflection;
import rasta.lang.RastaSourceLocation;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaUnionTuple;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionUnit;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;

/** Member access and uniform UFCS method call syntax. */
public final class FieldNode extends RastaNode {

    private final String field;
    private final SlotRef methodRef;
    private final RastaTraitRegistry traitRegistry;
    private record UnionCache(RastaUnionType type, RastaUnionVariant variant,
            RastaFunction constructor) {
    }

    private volatile UnionCache unionCache;

    @Child
    private RastaNode base;

    public FieldNode(String field, SlotRef methodRef, RastaNode base) {
        this(field, methodRef, base, new RastaTraitRegistry());
    }

    public FieldNode(String field, SlotRef methodRef, RastaNode base,
            RastaTraitRegistry traitRegistry) {
        this.field = field;
        this.methodRef = methodRef;
        this.base = base;
        this.traitRegistry = traitRegistry;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object value = base.execute(frame);
        if (value instanceof RastaUnionType unionType) {
            return resolveUnionType(frame, unionType);
        }
        return resolveValue(frame, value, field, methodRef, traitRegistry, sourceLocation());
    }

    private Object resolveUnionType(VirtualFrame frame, RastaUnionType unionType) {
        if ("Tag".equals(field)) {
            return unionType.tagEnum();
        }
        UnionCache cache = unionCache;
        if (cache == null || cache.type() != unionType) {
            RastaUnionVariant found = unionType.findVariant(field);
            RastaFunction constructor = null;
            if (found != null && !found.isUnit()) {
                constructor = RastaFunction.builtin(found.name(), found.arity(),
                        (args) -> constructUnion(unionType, found, args));
            }
            cache = new UnionCache(unionType, found, constructor);
            unionCache = cache;
        }
        RastaFunction constructor = cache.constructor();
        if (constructor != null) {
            return constructor;
        }
        RastaUnionVariant variant = cache.variant();
        if (variant != null) {
            return new RastaUnionUnit(unionType, variant);
        }
        Object method = boundMethod(frame, field, unionType, methodRef);
        if (method != null) {
            return method;
        }
        throw panic("union " + unionType.name() + " has no variant " + field);
    }

    static Object resolveValue(VirtualFrame frame, Object value, String field, SlotRef methodRef) {
        return resolveValue(frame, value, field, methodRef, new RastaTraitRegistry(), null);
    }

    static Object resolveValue(VirtualFrame frame, Object value, String field, SlotRef methodRef,
            RastaTraitRegistry traitRegistry) {
        return resolveValue(frame, value, field, methodRef, traitRegistry, null);
    }

    static Object resolveValue(VirtualFrame frame, Object value, String field, SlotRef methodRef,
            RastaTraitRegistry traitRegistry, RastaSourceLocation location) {
        if (value instanceof RastaRef ref) {
            if ("get".equals(field)) {
                return new RastaBoundMethod("get", RastaFunction.builtin("get", 1,
                        (args) -> ((RastaRef) args[1]).get()), value);
            }
            if ("set".equals(field)) {
                return new RastaBoundMethod("set", RastaFunction.builtin("set", 2,
                        (args) -> {
                            ((RastaRef) args[1]).set(args[2]);
                            return RastaValues.UNIT;
                        }), value);
            }
        }
        if (value instanceof RastaReflection reflection) {
            Object result = reflectionField(reflection, field);
            if (result != null) {
                return result;
            }
        }
        if (value instanceof RastaJavaClass javaClass) {
            Object member = JavaFfi.member(javaClass, field);
            if (member != null) {
                return member;
            }
        }
        if (value instanceof RastaJavaObject javaObject) {
            Object member = JavaFfi.member(javaObject, field);
            if (member != null) {
                return member;
            }
        }
        if (value instanceof RastaChannel channel) {
            Object method = channel.method(field);
            if (method != null) {
                return method;
            }
        }
        if (value instanceof RastaAtomic atomic) {
            Object method = atomic.method(field);
            if (method != null) {
                return method;
            }
        }
        if (value instanceof RastaHostObject host) {
            Object member = host.member(field);
            if (member != null) {
                return member;
            }
        }
        if (value instanceof RastaErr err && "value".equals(field)) {
            return err.value();
        }
        if (value instanceof String text) {
            if ("length".equals(field)) {
                return (long) text.length();
            }
            if ("byteLength".equals(field)) {
                return (long) text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            }
            Object textMethod = textMethod(text, field);
            if (textMethod != null) {
                return textMethod;
            }
        }
        if (value instanceof RastaEnumType enumType) {
            int idx = enumType.indexOf(field);
            if (idx >= 0) {
                return enumType.variant(idx);
            }
            Object traitMethod = traitBoundMethod(traitRegistry, field, value);
            if (traitMethod != null) {
                return traitMethod;
            }
            Object method = boundMethod(frame, field, value, methodRef);
            if (method != null) {
                return method;
            }
            throw RastaPanic.at("enum " + enumType.name() + " has no variant " + field,
                    location);
        }
        if (value instanceof RastaUnionType unionType) {
            if ("Tag".equals(field)) {
                return unionType.tagEnum();
            }
            RastaUnionVariant variant = unionType.findVariant(field);
            if (variant != null) {
                if (variant.isUnit()) {
                    return new RastaUnionUnit(unionType, variant);
                }
                return RastaFunction.builtin(variant.name(), variant.arity(),
                        (args) -> constructUnion(unionType, variant, args));
            }
            Object method = boundMethod(frame, field, value, methodRef);
            if (method != null) {
                return method;
            }
            throw RastaPanic.at("union " + unionType.name() + " has no variant " + field,
                    location);
        }
        if (value instanceof RastaStructValue struct) {
            if (struct.hasField(field)) {
                return struct.get(field);
            }
            Object traitMethod = traitBoundMethod(traitRegistry, field, value);
            if (traitMethod != null) {
                return traitMethod;
            }
            Object method = boundMethod(frame, field, value, methodRef);
            if (method != null) {
                return method;
            }
            throw RastaPanic.at("struct " + struct.type().name() + " has no field ." + field,
                    location);
        }
        if (value instanceof RastaTuple tuple) {
            try {
                int idx = Integer.parseInt(field);
                if (idx >= 0 && idx < tuple.items().size()) {
                    return tuple.items().get(idx);
                }
            } catch (NumberFormatException ignored) {
                // fall through to method lookup
            }
            Object traitMethod = traitBoundMethod(traitRegistry, field, value);
            if (traitMethod != null) {
                return traitMethod;
            }
            Object method = boundMethod(frame, field, value, methodRef);
            if (method != null) {
                return method;
            }
            throw RastaPanic.at("tuple has no index ." + field
                    + " (size " + tuple.items().size() + ")", location);
        }
        Object traitMethod = traitBoundMethod(traitRegistry, field, value);
        if (traitMethod != null) {
            return traitMethod;
        }
        Object method = boundMethod(frame, field, value, methodRef);
        if (method != null) {
            return method;
        }
        throw RastaPanic.at("no field ." + field + " on " + RastaValues.typeName(value),
                location);
    }

    private static Object textMethod(String text, String field) {
        RastaFunction function = switch (field) {
            case "trim" -> RastaFunction.builtin("trim", 1, (args) -> text.trim());
            case "upper" -> RastaFunction.builtin("upper", 1, (args) -> text.toUpperCase());
            case "lower" -> RastaFunction.builtin("lower", 1, (args) -> text.toLowerCase());
            case "contains" -> RastaFunction.builtin("contains", 2,
                    (args) -> text.contains(textArg(args, 2, "contains")));
            case "startsWith" -> RastaFunction.builtin("startsWith", 2,
                    (args) -> text.startsWith(textArg(args, 2, "startsWith")));
            case "endsWith" -> RastaFunction.builtin("endsWith", 2,
                    (args) -> text.endsWith(textArg(args, 2, "endsWith")));
            case "replace" -> RastaFunction.builtin("replace", 3,
                    (args) -> text.replace(textArg(args, 2, "replace"),
                            textArg(args, 3, "replace")));
            case "substring" -> RastaFunction.builtin("substring", 3, (args) -> {
                long start = RastaValues.asInt(args[2], "substring");
                long end = RastaValues.asInt(args[3], "substring");
                if (start < 0 || end > text.length() || start > end) {
                    throw new RastaPanic("substring: want 0 <= start <= end <= "
                            + text.length() + ", got " + start + ".." + end);
                }
                return text.substring((int) start, (int) end);
            });
            case "indexOf" -> RastaFunction.builtin("indexOf", 2,
                    (args) -> (long) text.indexOf(textArg(args, 2, "indexOf")));
            case "lastIndexOf" -> RastaFunction.builtin("lastIndexOf", 2,
                    (args) -> (long) text.lastIndexOf(textArg(args, 2, "lastIndexOf")));
            case "charAt" -> RastaFunction.builtin("charAt", 2, (args) -> {
                long index = RastaValues.asInt(args[2], "charAt");
                if (index < 0 || index >= text.length()) {
                    throw new RastaPanic("charAt out of bounds: " + index + " (length "
                            + text.length() + ")");
                }
                return text.substring((int) index, (int) index + 1);
            });
            case "repeat" -> RastaFunction.builtin("repeat", 2, (args) -> {
                long count = RastaValues.asInt(args[2], "repeat");
                if (count < 0 || count > 1_000_000L) {
                    throw new RastaPanic("repeat: count must be non-negative, got " + count);
                }
                return text.repeat((int) count);
            });
            case "bytes" -> RastaFunction.builtin("bytes", 1,
                    (args) -> RastaBytes.fromText(text));
            default -> null;
        };
        return function == null ? null : new RastaBoundMethod(field, function, text);
    }

    private static String textArg(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof String text) {
            return text;
        }
        throw new RastaPanic(method + " wants Text, got " + RastaValues.typeName(value));
    }

    private static Object traitBoundMethod(RastaTraitRegistry registry, String name, Object receiver) {
        if (registry == null) {
            return null;
        }
        RastaFunction implementation = registry.method(RastaValues.typeName(receiver), name);
        return implementation == null ? null : new RastaBoundMethod(name, implementation, receiver);
    }

    private static Object constructUnion(RastaUnionType type, RastaUnionVariant variant, Object[] args) {
        int arity = args.length - 1;
        if (arity == 1) {
            return new RastaUnionTuple(type, variant, args[1]);
        }
        if (arity == 2) {
            return new RastaUnionTuple(type, variant, args[1], args[2]);
        }
        Object[] payload = new Object[arity];
        System.arraycopy(args, 1, payload, 0, arity);
        return new RastaUnionTuple(type, variant, payload);
    }

    private static Object boundMethod(VirtualFrame frame, String name, Object receiver,
            SlotRef methodRef) {
        if (methodRef == null || !methodRef.resolved()) {
            return null;
        }
        Object candidate = readSlot(frame, methodRef.depth(), methodRef.slot());
        if (candidate == RastaValues.UNBOUND) {
            return null;
        }
        if (candidate instanceof RastaFunction target && target.arity() >= 1) {
            return new RastaBoundMethod(name, target, receiver);
        }
        return null;
    }

    private static Object reflectionField(RastaReflection reflection, String name) {
        switch (name) {
            case "kind":
                return reflection.kind();
            case "name":
                return reflection.name();
            case "arity":
                return (long) reflection.arity();
            case "field_count":
                return (long) reflection.fieldNames().size();
            case "field_names":
                return tupleOrUnit(reflection.fieldNames());
            case "field_types":
                return tupleOrUnit(reflection.fieldTypes());
            case "variant_count":
                return (long) reflection.variantNames().size();
            case "variant_names":
                return tupleOrUnit(reflection.variantNames());
            case "variant_arities": {
                List<Object> values = new ArrayList<>();
                for (Integer arity : reflection.variantArities()) {
                    values.add((long) arity);
                }
                return values.isEmpty() ? RastaValues.UNIT : new RastaTuple(values);
            }
            case "variant_types": {
                if (reflection.variantTypes().isEmpty()) {
                    return RastaValues.UNIT;
                }
                List<Object> values = new ArrayList<>();
                for (List<String> payloadTypes : reflection.variantTypes()) {
                    values.add(payloadTypes.isEmpty()
                            ? RastaValues.UNIT
                            : new RastaTuple(new ArrayList<Object>(payloadTypes)));
                }
                return new RastaTuple(values);
            }
            default:
                return null;
        }
    }

    private static Object tupleOrUnit(List<String> values) {
        if (values.isEmpty()) {
            return RastaValues.UNIT;
        }
        return new RastaTuple(new ArrayList<Object>(values));
    }
}
