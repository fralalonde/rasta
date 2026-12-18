package rasta.lang.patterns;

import java.util.List;

/** Parsed pattern syntax for {@code match} expressions. */
public abstract class RastaPattern {

    private int line;
    private int column;

    public RastaPattern setPosition(int line, int column) {
        this.line = line;
        this.column = column;
        return this;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }

    public static final class Wildcard extends RastaPattern {
    }

    public static final class Bind extends RastaPattern {
        private final String name;

        public Bind(String name) {
            this.name = name;
        }

        public String name() {
            return name;
        }
    }

    public static final class Literal extends RastaPattern {
        private final Object literal;

        public Literal(Object literal) {
            this.literal = literal;
        }

        public Object literal() {
            return literal;
        }
    }

    public static final class Tuple extends RastaPattern {
        private final List<RastaPattern> items;

        public Tuple(List<RastaPattern> items) {
            this.items = List.copyOf(items);
        }

        public List<RastaPattern> items() {
            return items;
        }
    }

    public record Field(String name, RastaPattern pattern) {
    }

    public static final class Struct extends RastaPattern {
        private final String typeName;
        private final List<Field> fields;

        public Struct(String typeName, List<Field> fields) {
            this.typeName = typeName;
            this.fields = List.copyOf(fields);
        }

        public String typeName() {
            return typeName;
        }

        public List<Field> fields() {
            return fields;
        }
    }

    public static final class Path extends RastaPattern {
        private final List<String> parts;
        private final List<RastaPattern> args;

        public Path(List<String> parts, List<RastaPattern> args) {
            this.parts = List.copyOf(parts);
            this.args = args == null ? null : List.copyOf(args);
        }

        public List<String> parts() {
            return parts;
        }

        /** null = no parentheses; empty list = empty parentheses. */
        public List<RastaPattern> args() {
            return args;
        }
    }
}
