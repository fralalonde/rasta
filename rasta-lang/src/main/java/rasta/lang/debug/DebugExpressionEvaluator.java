package rasta.lang.debug;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import rasta.lang.RastaCallable;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaErr;
import rasta.lang.RastaFunction;
import rasta.lang.RastaJavaCallable;
import rasta.lang.RastaRustLibrary;
import rasta.lang.RastaPanic;
import rasta.lang.RastaRef;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionUnit;
import rasta.lang.RastaUnionValue;
import rasta.lang.RastaValues;
import rasta.lang.nodes.BinaryNode;
import rasta.lang.nodes.BlockNode;
import rasta.lang.nodes.CallNode;
import rasta.lang.nodes.ExprNode;
import rasta.lang.nodes.FieldNode;
import rasta.lang.nodes.LiteralNode;
import rasta.lang.nodes.RefNode;
import rasta.lang.nodes.StructLitNode;
import rasta.lang.nodes.TupleNode;
import rasta.lang.nodes.UnaryNode;
import rasta.lang.nodes.UnwrapNode;
import rasta.lang.nodes.VarNode;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;

/** Small expression evaluator over captured frame locals for DAP evaluate requests. */
public final class DebugExpressionEvaluator {

    private DebugExpressionEvaluator() {
    }

    public static Object eval(String expression, Map<String, Object> locals) {
        BlockNode program;
        try {
            program = new Parser(new Lexer(expression, "<evaluate>").tokenize(), "<evaluate>")
                    .parseProgram();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("bad expression: " + e.getMessage(), e);
        }
        ExprNode[] statements = program.statements();
        if (statements.length != 1) {
            throw new IllegalArgumentException("evaluate wants one expression");
        }
        Map<String, Object> env = new LinkedHashMap<>(locals == null ? Map.of() : locals);
        return evalNode(statements[0], env);
    }

    private static Object evalNode(ExprNode node, Map<String, Object> env) {
        if (node instanceof LiteralNode literal) {
            return literal.value();
        }
        if (node instanceof VarNode var) {
            if (!env.containsKey(var.name())) {
                throw new IllegalArgumentException("unbound: " + var.name());
            }
            return env.get(var.name());
        }
        if (node instanceof TupleNode tuple) {
            List<Object> values = new ArrayList<>();
            for (ExprNode item : tuple.items()) {
                values.add(evalNode(item, env));
            }
            return new RastaTuple(values);
        }
        if (node instanceof RefNode ref) {
            return new RastaRef(evalNode(ref.inner(), env));
        }
        if (node instanceof UnwrapNode unwrap) {
            Object value = evalNode(unwrap.inner(), env);
            if (value instanceof RastaErr err) {
                throw new RastaPanic(RastaValues.display(err.value()));
            }
            return value;
        }
        if (node instanceof UnaryNode unary) {
            Object value = evalNode(unary.operand(), env);
            return switch (unary.op()) {
                case "!" -> !asBool(value);
                case "-" -> negate(value);
                default -> throw new IllegalArgumentException("unsupported unary: " + unary.op());
            };
        }
        if (node instanceof BinaryNode binary) {
            return evalBinary(binary, env);
        }
        if (node instanceof FieldNode field) {
            Object base = evalNode(field.base(), env);
            return member(base, field.field());
        }
        if (node instanceof CallNode call) {
            return evalCall(call, env);
        }
        if (node instanceof StructLitNode literal) {
            throw new IllegalArgumentException(
                    "struct literals are not supported in evaluate; construct values in code");
        }
        throw new IllegalArgumentException("unsupported expression: "
                + node.getClass().getSimpleName());
    }

    private static Object evalBinary(BinaryNode binary, Map<String, Object> env) {
        String op = binary.op();
        if ("&&".equals(op)) {
            return asBool(evalNode(binary.left(), env)) && asBool(evalNode(binary.right(), env));
        }
        if ("||".equals(op)) {
            return asBool(evalNode(binary.left(), env)) || asBool(evalNode(binary.right(), env));
        }
        Object left = evalNode(binary.left(), env);
        Object right = evalNode(binary.right(), env);
        if ("in".equals(op)) {
            if (right instanceof rasta.lang.RastaBitset bitset) {
                return bitset.contains(left);
            }
            throw new IllegalArgumentException("in wants a bitset on the right");
        }
        if ("==".equals(op) || "!=".equals(op)) {
            boolean eq = Objects.equals(left, right)
                    || (isNumber(left) && isNumber(right)
                    && ((Number) left).doubleValue() == ((Number) right).doubleValue());
            if (left instanceof RastaEnumValue || right instanceof RastaEnumValue) {
                if (!(left instanceof RastaEnumValue le) || !(right instanceof RastaEnumValue re)) {
                    throw new IllegalArgumentException("cannot compare enum with non-enum");
                }
                eq = le.type().name().equals(re.type().name())
                        && le.variant().equals(re.variant());
            }
            return "==".equals(op) ? eq : !eq;
        }
        if (op.equals("|") || op.equals("&") || op.equals("-")) {
            if (left instanceof rasta.lang.RastaBitset lb && right instanceof rasta.lang.RastaBitset rb) {
                return switch (op) {
                    case "|" -> lb.union(rb);
                    case "&" -> lb.intersect(rb);
                    default -> lb.difference(rb);
                };
            }
        }
        if (op.equals("+") && (left instanceof String || right instanceof String)) {
            return RastaValues.display(left) + RastaValues.display(right);
        }
        if (op.equals("+") || op.equals("-") || op.equals("*") || op.equals("/")
                || op.equals("%")) {
            if (left instanceof Long ll && right instanceof Long rr) {
                return switch (op) {
                    case "+" -> ll + rr;
                    case "-" -> ll - rr;
                    case "*" -> ll * rr;
                    case "/" -> {
                        if (rr == 0) {
                            throw new RastaPanic("divide by zero");
                        }
                        yield ll / rr;
                    }
                    default -> {
                        if (rr == 0) {
                            throw new RastaPanic("modulo by zero");
                        }
                        yield ll % rr;
                    }
                };
            }
            double dl = asDouble(left);
            double dr = asDouble(right);
            return switch (op) {
                case "+" -> dl + dr;
                case "-" -> dl - dr;
                case "*" -> dl * dr;
                case "/" -> dl / dr;
                default -> dl % dr;
            };
        }
        if (op.equals("<") || op.equals("<=") || op.equals(">") || op.equals(">=")) {
            if (left instanceof RastaEnumValue le && right instanceof RastaEnumValue re) {
                if (!le.type().name().equals(re.type().name())) {
                    throw new IllegalArgumentException("enum types differ");
                }
                int cmp = Integer.compare(le.ordinal(), re.ordinal());
                return compareResult(cmp, op);
            }
            if (left instanceof String ls && right instanceof String rs) {
                return compareResult(ls.compareTo(rs), op);
            }
            if (isNumber(left) && isNumber(right)) {
                int cmp = isLong(left) && isLong(right)
                        ? Long.compare(asLong(left), asLong(right))
                        : Double.compare(asDouble(left), asDouble(right));
                return compareResult(cmp, op);
            }
            throw new IllegalArgumentException(op + ": unsupported operands");
        }
        throw new IllegalArgumentException("unsupported operator: " + op);
    }

    private static Object evalCall(CallNode call, Map<String, Object> env) {
        ExprNode[] argNodes = call.args();
        Object[] values = new Object[argNodes.length];
        for (int i = 0; i < argNodes.length; i++) {
            values[i] = evalNode(argNodes[i], env);
        }
        if (call.callee() instanceof VarNode var) {
            String name = var.name();
            Object builtin = builtin(name, values);
            if (builtin != BuiltinsMarker.NOT_BUILTIN) {
                return builtin;
            }
            if (env.containsKey(name)) {
                return invoke(env.get(name), values);
            }
            throw new IllegalArgumentException("unknown function: " + name);
        }
        if (call.callee() instanceof FieldNode field) {
            if (field.base() instanceof VarNode baseVar && env.get(baseVar.name()) instanceof RastaRef cell) {
                if ("get".equals(field.field()) && values.length == 0) {
                    return cell.get();
                }
                if ("set".equals(field.field()) && values.length == 1) {
                    cell.set(values[0]);
                    return RastaValues.UNIT;
                }
            }
            Object receiver = evalNode(field.base(), env);
            if (receiver instanceof RastaRef cell) {
                if ("get".equals(field.field()) && values.length == 0) {
                    return cell.get();
                }
                if ("set".equals(field.field()) && values.length == 1) {
                    cell.set(values[0]);
                    return RastaValues.UNIT;
                }
            }
            return invoke(member(receiver, field.field()), values);
        }
        Object callee = evalNode(call.callee(), env);
        return invoke(callee, values);
    }

    private enum BuiltinsMarker { NOT_BUILTIN }

    private static Object builtin(String name, Object[] args) {
        return switch (name) {
            case "len" -> {
                if (args.length != 1) {
                    throw new IllegalArgumentException("len wants 1 arg");
                }
                if (args[0] instanceof String s) {
                    yield (long) s.length();
                }
                if (args[0] instanceof RastaTuple tuple) {
                    yield (long) tuple.items().size();
                }
                throw new IllegalArgumentException("len wants Text or Tuple");
            }
            case "ord" -> {
                if (args.length == 1 && args[0] instanceof RastaEnumValue e) {
                    yield (long) e.ordinal();
                }
                throw new IllegalArgumentException("ord wants an enum");
            }
            case "succ", "pred" -> {
                if (args.length != 1 || !(args[0] instanceof RastaEnumValue e)) {
                    throw new IllegalArgumentException(name + " wants an enum");
                }
                int ordinal = e.ordinal() + ("succ".equals(name) ? 1 : -1);
                if (ordinal < 0 || ordinal >= e.type().variants().size()) {
                    throw new IllegalArgumentException(name + " out of enum range");
                }
                yield e.type().variant(ordinal);
            }
            case "discriminant" -> {
                if (args.length == 1 && args[0] instanceof RastaUnionValue union) {
                    yield new RastaEnumValue(union.type().tagEnum(), union.variant().name(),
                            union.variant().ordinal());
                }
                throw new IllegalArgumentException("discriminant wants a union");
            }
            default -> BuiltinsMarker.NOT_BUILTIN;
        };
    }

    private static Object invoke(Object callee, Object[] args) {
        if (callee instanceof RastaFunction fn) {
            if (fn.arity() != args.length) {
                throw new IllegalArgumentException(fn.name() + " wants " + fn.arity()
                        + " args, got " + args.length);
            }
            Object[] callArgs = new Object[args.length + 1];
            System.arraycopy(args, 0, callArgs, 1, args.length);
            return fn.callFast(callArgs);
        }
        if (callee instanceof RastaCallable callable) {
            Object[] callArgs = new Object[args.length + 1];
            System.arraycopy(args, 0, callArgs, 1, args.length);
            return callable.call(callArgs);
        }
        if (callee instanceof RastaJavaCallable javaCallable) {
            Object[] callArgs = new Object[args.length + 1];
            System.arraycopy(args, 0, callArgs, 1, args.length);
            return javaCallable.call(callArgs);
        }
        throw new IllegalArgumentException("not callable: " + RastaValues.typeName(callee));
    }

    private static Object member(Object base, String field) {
        if (base instanceof RastaStructValue struct) {
            if (!struct.hasField(field)) {
                throw new IllegalArgumentException("struct " + struct.type().name()
                        + " has no field ." + field);
            }
            return struct.get(field);
        }
        if (base instanceof RastaTuple tuple) {
            int index;
            try {
                index = Integer.parseInt(field);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("tuple has no field ." + field);
            }
            if (index < 0 || index >= tuple.items().size()) {
                throw new IllegalArgumentException("tuple has no index ." + field);
            }
            return tuple.items().get(index);
        }
        if (base instanceof String text) {
            if ("length".equals(field)) {
                return (long) text.length();
            }
            throw new IllegalArgumentException("Text has no field ." + field);
        }
        if (base instanceof RastaErr err && "value".equals(field)) {
            return err.value();
        }
        if (base instanceof RastaEnumType enumType) {
            int index = enumType.indexOf(field);
            if (index >= 0) {
                return enumType.variant(index);
            }
            throw new IllegalArgumentException("enum has no variant " + field);
        }
        if (base instanceof RastaUnionType union) {
            if ("Tag".equals(field)) {
                return union.tagEnum();
            }
            var variant = union.findVariant(field);
            if (variant != null) {
                if (variant.isUnit()) {
                    return new RastaUnionUnit(union, variant);
                }
                throw new IllegalArgumentException("union payload constructor needs runtime call");
            }
            throw new IllegalArgumentException("union has no variant " + field);
        }
        if (base instanceof RastaRustLibrary library) {
            return library.member(field);
        }
        if (base instanceof RastaRef) {
            throw new IllegalArgumentException("ref uses .get()/.set(value)");
        }
        throw new IllegalArgumentException("no field ." + field + " on "
                + RastaValues.typeName(base));
    }

    private static Object negate(Object value) {
        if (value instanceof Long l) {
            return -l;
        }
        if (value instanceof Double d) {
            return -d;
        }
        throw new IllegalArgumentException("- wants a number");
    }

    private static boolean asBool(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        throw new IllegalArgumentException("want Bool, got " + RastaValues.typeName(value));
    }

    private static boolean isNumber(Object value) {
        return value instanceof Long || value instanceof Double;
    }

    private static boolean isLong(Object value) {
        return value instanceof Long;
    }

    private static long asLong(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        throw new IllegalArgumentException("want a number");
    }

    private static double asDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        throw new IllegalArgumentException("want a number");
    }

    private static boolean compareResult(int cmp, String op) {
        return switch (op) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            default -> cmp >= 0;
        };
    }
}
