package rasta.lang.types;

import java.util.ArrayList;
import java.util.List;

/** Parsed type annotation in Rasta source. Pure syntax; resolved by TypeChecker. */
public abstract class TypeSyntax {

    private final int line;
    private final int col;

    protected TypeSyntax(int line, int col) {
        this.line = line;
        this.col = col;
    }

    public int line() {
        return line;
    }

    public int column() {
        return col;
    }

    public abstract String format();

    @Override
    public String toString() {
        return format();
    }

    public static final class Named extends TypeSyntax {
        private final String name;
        private final List<TypeSyntax> args;

        public Named(String name, List<TypeSyntax> args, int line, int col) {
            super(line, col);
            this.name = name;
            this.args = List.copyOf(args);
        }

        public String name() {
            return name;
        }

        public List<TypeSyntax> args() {
            return args;
        }

        @Override
        public String format() {
            StringBuilder sb = new StringBuilder(name);
            if (!args.isEmpty()) {
                sb.append('<');
                for (int i = 0; i < args.size(); i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(args.get(i).format());
                }
                sb.append('>');
            }
            return sb.toString();
        }
    }

    /** {@code bitset of Tide} or {@code bitset of 0..63}. */
    public static final class Bitset extends TypeSyntax {
        private final TypeSyntax enumDomain;
        private final long min;
        private final long max;
        private final boolean range;

        public Bitset(TypeSyntax enumDomain, long min, long max, boolean range,
                int line, int col) {
            super(line, col);
            this.enumDomain = enumDomain;
            this.min = min;
            this.max = max;
            this.range = range;
        }

        public TypeSyntax enumDomain() {
            return enumDomain;
        }

        public long min() {
            return min;
        }

        public long max() {
            return max;
        }

        public boolean range() {
            return range;
        }

        @Override
        public String format() {
            return range
                    ? "bitset of " + min + ".." + max
                    : "bitset of " + enumDomain.format();
        }
    }

    public static final class Unit extends TypeSyntax {
        public Unit(int line, int col) {
            super(line, col);
        }

        @Override
        public String format() {
            return "()";
        }
    }

    public static final class Tuple extends TypeSyntax {
        private final List<TypeSyntax> items;

        public Tuple(List<TypeSyntax> items, int line, int col) {
            super(line, col);
            this.items = List.copyOf(items);
        }

        public List<TypeSyntax> items() {
            return items;
        }

        @Override
        public String format() {
            StringBuilder sb = new StringBuilder("(");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(items.get(i).format());
            }
            if (items.size() == 1) {
                sb.append(',');
            }
            return sb.append(')').toString();
        }
    }

    public static final class Union extends TypeSyntax {
        private final List<TypeSyntax> members;

        public Union(List<TypeSyntax> members, int line, int col) {
            super(line, col);
            this.members = List.copyOf(members);
        }

        public List<TypeSyntax> members() {
            return members;
        }

        @Override
        public String format() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < members.size(); i++) {
                if (i > 0) {
                    sb.append(" | ");
                }
                sb.append(members.get(i).format());
            }
            return sb.toString();
        }
    }

    public static final class Function extends TypeSyntax {
        private final TypeSyntax from;
        private final TypeSyntax to;

        public Function(TypeSyntax from, TypeSyntax to, int line, int col) {
            super(line, col);
            this.from = from;
            this.to = to;
        }

        public TypeSyntax from() {
            return from;
        }

        public TypeSyntax to() {
            return to;
        }

        @Override
        public String format() {
            String left = from instanceof Union || from instanceof Function
                    ? "(" + from.format() + ")" : from.format();
            return left + " -> " + to.format();
        }
    }

    public static final class Ref extends TypeSyntax {
        private final TypeSyntax inner;

        public Ref(TypeSyntax inner, int line, int col) {
            super(line, col);
            this.inner = inner;
        }

        public TypeSyntax inner() {
            return inner;
        }

        @Override
        public String format() {
            return "ref " + inner.format();
        }
    }

    /** Flatten and deduplicate syntax-level union alternatives while preserving order. */
    public static TypeSyntax union(List<TypeSyntax> raw, int line, int col) {
        List<TypeSyntax> flat = new ArrayList<>();
        for (TypeSyntax item : raw) {
            if (item instanceof Union nested) {
                for (TypeSyntax member : nested.members()) {
                    if (!containsSame(flat, member)) {
                        flat.add(member);
                    }
                }
            } else if (!containsSame(flat, item)) {
                flat.add(item);
            }
        }
        if (flat.size() == 1) {
            return flat.get(0);
        }
        return new Union(flat, line, col);
    }

    private static boolean containsSame(List<TypeSyntax> list, TypeSyntax candidate) {
        String text = candidate.format();
        for (TypeSyntax existing : list) {
            if (existing.format().equals(text)) {
                return true;
            }
        }
        return false;
    }
}
