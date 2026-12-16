package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.Env;
import rasta.lang.JavaFfi;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaErr;
import rasta.lang.RastaFunction;
import rasta.lang.RastaJavaClass;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaPanic;
import rasta.lang.RastaReflection;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaUnionTuple;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionUnit;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;

/**
 * Member access and uniform method call syntax:
 * {@code receiver.field} reads fields; {@code receiver.fn(args)} desugars to
 * {@code fn(receiver, args)} when the member is a method/function. Fields win over
 * methods of the same name.
 */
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
        if (value instanceof RastaErr err && "value".equals(field)) {
            return err.value();
        }
        if (value instanceof String text && "length".equals(field)) {
            return (long) text.length();
        }
        if (value instanceof RastaEnumType enumType) {
            int idx = enumType.indexOf(field);
            if (idx >= 0) {
                return enumType.variant(idx);
            }
            Object method = boundMethod(env, field, value);
            if (method != null) {
                return method;
            }
            throw new RastaPanic("enum " + enumType.name() + " has no variant " + field);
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
                        (args, caller) -> new RastaUnionTuple(unionType, variant, args));
            }
            Object method = boundMethod(env, field, value);
            if (method != null) {
                return method;
            }
            throw new RastaPanic("union " + unionType.name() + " has no variant " + field);
        }
        if (value instanceof RastaStructValue struct) {
            if (struct.hasField(field)) {
                return struct.get(field);
            }
            Object method = boundMethod(env, field, value);
            if (method != null) {
                return method;
            }
            throw new RastaPanic("struct " + struct.type().name() + " has no field ." + field);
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
            Object method = boundMethod(env, field, value);
            if (method != null) {
                return method;
            }
            throw new RastaPanic("tuple has no index ." + field
                    + " (size " + tuple.items().size() + ")");
        }
        Object method = boundMethod(env, field, value);
        if (method != null) {
            return method;
        }
        throw new RastaPanic("no field ." + field + " on " + RastaValues.typeName(value));
    }

    /** UFCS: receiver.name(args) binds receiver as the first argument of function name. */
    private static Object boundMethod(Env env, String name, Object receiver) {
        Object candidate = env.lookupOrNull(name);
        if (candidate instanceof RastaFunction target && target.arity() >= 1) {
            int boundArity = target.arity() - 1;
            return RastaFunction.builtin(name, boundArity, (args, caller) -> {
                List<Object> all = new ArrayList<>(args.size() + 1);
                all.add(receiver);
                all.addAll(args);
                return target.call(all, caller);
            });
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
