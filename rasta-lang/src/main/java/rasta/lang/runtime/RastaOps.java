package rasta.lang.runtime;

import java.util.Objects;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/** Strict runtime operations shared by specialized and fallback paths. */
public final class RastaOps {

    private RastaOps() {
    }

    public static boolean equal(Object l, Object r) {
        if (l instanceof RastaEnumValue || r instanceof RastaEnumValue) {
            if (!(l instanceof RastaEnumValue le) || !(r instanceof RastaEnumValue re)) {
                throw new RastaPanic("cannot compare enum and " + RastaValues.typeName(
                        l instanceof RastaEnumValue ? r : l));
            }
            if (!le.type().equals(re.type())) {
                throw new RastaPanic("enum types differ: " + le.type().name()
                        + " and " + re.type().name());
            }
            return le.equals(re);
        }
        if (isNumber(l) && isNumber(r)) {
            if (l instanceof Long ll && r instanceof Long rl) {
                return ll.longValue() == rl.longValue();
            }
            return ((Number) l).doubleValue() == ((Number) r).doubleValue();
        }
        return Objects.equals(l, r);
    }

    public static boolean compare(Object l, Object r, String operator) {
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

    public static boolean compareDouble(long l, double r, String operator) {
        return compareDouble((double) l, r, operator);
    }

    public static boolean compareDouble(double l, long r, String operator) {
        return compareDouble(l, (double) r, operator);
    }

    public static boolean compareDouble(double l, double r, String operator) {
        int cmp = Double.compare(l, r);
        return switch (operator) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> throw new RastaPanic("bad comparison: " + operator);
        };
    }

    public static boolean compareLong(long l, long r, String operator) {
        return switch (operator) {
            case "<" -> l < r;
            case "<=" -> l <= r;
            case ">" -> l > r;
            case ">=" -> l >= r;
            default -> throw new RastaPanic("bad comparison: " + operator);
        };
    }

    public static boolean compareEnum(RastaEnumValue l, RastaEnumValue r, String operator) {
        if (!l.type().equals(r.type())) {
            throw new RastaPanic(operator + ": enum types differ: " + l.type().name()
                    + " and " + r.type().name());
        }
        int cmp = Integer.compare(l.ordinal(), r.ordinal());
        return switch (operator) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> throw new RastaPanic("bad comparison: " + operator);
        };
    }

    public static boolean compareString(String l, String r, String operator) {
        int cmp = l.compareTo(r);
        return switch (operator) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            default -> throw new RastaPanic("bad comparison: " + operator);
        };
    }

    public static boolean isNumber(Object value) {
        return value instanceof Long || value instanceof Double;
    }

    public static RastaPanic wantNumbers(String operator, Object l, Object r) {
        return new RastaPanic(operator + ": want numbers, got " + RastaValues.typeName(l)
                + " and " + RastaValues.typeName(r));
    }
}
