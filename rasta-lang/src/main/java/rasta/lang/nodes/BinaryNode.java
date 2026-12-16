package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaPanic;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaValues;

/** Arithmetic, comparison, equality, short-circuit bool ops. Strict types. */
public final class BinaryNode extends ExprNode {

    private final String op;

    @Child
    private ExprNode left;

    @Child
    private ExprNode right;

    public BinaryNode(String op, ExprNode left, ExprNode right) {
        this.op = op;
        this.left = left;
        this.right = right;
    }

    @Override
    public Object eval(Env env) {
        if ("&&".equals(op)) {
            Object l = left.eval(env);
            if (!RastaValues.truthy(l, "&&")) {
                return false;
            }
            return RastaValues.truthy(right.eval(env), "&&");
        }
        if ("||".equals(op)) {
            Object l = left.eval(env);
            if (RastaValues.truthy(l, "||")) {
                return true;
            }
            return RastaValues.truthy(right.eval(env), "||");
        }
        Object l = left.eval(env);
        Object r = right.eval(env);
        return switch (op) {
            case "+" -> plus(l, r);
            case "-" -> arith(l, r, op);
            case "*" -> arith(l, r, op);
            case "/" -> arith(l, r, op);
            case "%" -> arith(l, r, op);
            case "==" -> equal(l, r);
            case "!=" -> !equal(l, r);
            case "<" -> compare(l, r, op);
            case "<=" -> compare(l, r, op);
            case ">" -> compare(l, r, op);
            case ">=" -> compare(l, r, op);
            default -> throw new RastaPanic("unknown operator: " + op);
        };
    }

    private Object plus(Object l, Object r) {
        // Text + anything = text.
        if (l instanceof String ls) {
            return ls + RastaValues.display(r);
        }
        if (r instanceof String rs) {
            return RastaValues.display(l) + rs;
        }
        return arith(l, r, "+");
    }

    private Object arith(Object l, Object r, String operator) {
        if (l instanceof Long ll && r instanceof Long rl) {
            return switch (operator) {
                case "+" -> ll + rl;
                case "-" -> ll - rl;
                case "*" -> ll * rl;
                case "/" -> {
                    if (rl == 0L) {
                        throw new RastaPanic("divide by zero");
                    }
                    yield ll / rl;
                }
                case "%" -> {
                    if (rl == 0L) {
                        throw new RastaPanic("modulo by zero");
                    }
                    yield ll % rl;
                }
                default -> throw new RastaPanic("bad operator: " + operator);
            };
        }
        if (isNumber(l) && isNumber(r)) {
            double ld = ((Number) l).doubleValue();
            double rd = ((Number) r).doubleValue();
            return switch (operator) {
                case "+" -> ld + rd;
                case "-" -> ld - rd;
                case "*" -> ld * rd;
                case "/" -> ld / rd;
                case "%" -> ld % rd;
                default -> throw new RastaPanic("bad operator: " + operator);
            };
        }
        throw new RastaPanic(operator + ": want numbers, got " + RastaValues.typeName(l)
                + " and " + RastaValues.typeName(r));
    }

    private boolean equal(Object l, Object r) {
        if (l instanceof RastaEnumValue le || r instanceof RastaEnumValue re) {
            if (!(l instanceof RastaEnumValue lenum) || !(r instanceof RastaEnumValue renum)) {
                throw new RastaPanic("cannot compare enum and " + RastaValues.typeName(
                        l instanceof RastaEnumValue ? r : l));
            }
            if (!lenum.type().equals(renum.type())) {
                throw new RastaPanic("enum types differ: " + lenum.type().name()
                        + " and " + renum.type().name());
            }
            return lenum.equals(renum);
        }
        if (isNumber(l) && isNumber(r)) {
            if (l instanceof Long ll && r instanceof Long rl) {
                return ll.longValue() == rl.longValue();
            }
            return ((Number) l).doubleValue() == ((Number) r).doubleValue();
        }
        return java.util.Objects.equals(l, r);
    }

    private Object compare(Object l, Object r, String operator) {
        int cmp;
        if (l instanceof RastaEnumValue || r instanceof RastaEnumValue) {
            if (!(l instanceof RastaEnumValue le) || !(r instanceof RastaEnumValue re)) {
                throw new RastaPanic(operator + ": compare enums with enums only, got "
                        + RastaValues.typeName(l) + " and " + RastaValues.typeName(r));
            }
            if (!le.type().equals(re.type())) {
                throw new RastaPanic(operator + ": enum types differ: " + le.type().name()
                        + " and " + re.type().name());
            }
            cmp = Integer.compare(le.ordinal(), re.ordinal());
        } else if (isNumber(l) && isNumber(r)) {
            if (l instanceof Long ll && r instanceof Long rl) {
                cmp = Long.compare(ll, rl);
            } else {
                cmp = Double.compare(((Number) l).doubleValue(), ((Number) r).doubleValue());
            }
        } else if (l instanceof String ls && r instanceof String rs) {
            cmp = ls.compareTo(rs);
        } else {
            throw new RastaPanic(operator + ": want two numbers or two Texts, got "
                    + RastaValues.typeName(l) + " and " + RastaValues.typeName(r));
        }
        return switch (operator) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> throw new RastaPanic("bad comparison: " + operator);
        };
    }

    private static boolean isNumber(Object v) {
        return v instanceof Long || v instanceof Double;
    }
}
