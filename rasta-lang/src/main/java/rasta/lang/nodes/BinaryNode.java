package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaClot;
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
            default -> throw new RastaClot("unknown operator: " + op);
        };
    }

    private Object plus(Object l, Object r) {
        // Text + anything = text. Blunt, like Java but honest about it.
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
                        throw new RastaClot("divide by zero");
                    }
                    yield ll / rl;
                }
                case "%" -> {
                    if (rl == 0L) {
                        throw new RastaClot("modulo by zero");
                    }
                    yield ll % rl;
                }
                default -> throw new RastaClot("bad operator: " + operator);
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
                default -> throw new RastaClot("bad operator: " + operator);
            };
        }
        throw new RastaClot(operator + ": want numbers, got " + RastaValues.typeName(l)
                + " and " + RastaValues.typeName(r));
    }

    private boolean equal(Object l, Object r) {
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
        if (isNumber(l) && isNumber(r)) {
            if (l instanceof Long ll && r instanceof Long rl) {
                cmp = Long.compare(ll, rl);
            } else {
                cmp = Double.compare(((Number) l).doubleValue(), ((Number) r).doubleValue());
            }
        } else if (l instanceof String ls && r instanceof String rs) {
            cmp = ls.compareTo(rs);
        } else {
            throw new RastaClot(operator + ": want two numbers or two Texts, got "
                    + RastaValues.typeName(l) + " and " + RastaValues.typeName(r));
        }
        return switch (operator) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> throw new RastaClot("bad comparison: " + operator);
        };
    }

    private static boolean isNumber(Object v) {
        return v instanceof Long || v instanceof Double;
    }
}
