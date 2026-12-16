package rasta.lang.patterns;

import java.util.List;
import java.util.Map;
import rasta.lang.Env;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaErr;
import rasta.lang.RastaPanic;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaTuple;
import rasta.lang.RastaUnionValue;

/** Runtime pattern matching for {@code match} expressions. */
public abstract class RastaPattern {

    public abstract boolean match(Object value, Env env, Map<String, Object> bindings);

    public static final class Wildcard extends RastaPattern {
        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            return true;
        }
    }

    public static final class Bind extends RastaPattern {
        private final String name;

        public Bind(String name) {
            this.name = name;
        }

        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            if (bindings.containsKey(name)) {
                throw new RastaPanic("duplicate binding in pattern: " + name);
            }
            bindings.put(name, value);
            return true;
        }
    }

    public static final class Literal extends RastaPattern {
        private final Object literal;

        public Literal(Object literal) {
            this.literal = literal;
        }

        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            return java.util.Objects.equals(literal, value);
        }
    }

    public static final class Tuple extends RastaPattern {
        private final List<RastaPattern> items;

        public Tuple(List<RastaPattern> items) {
            this.items = List.copyOf(items);
        }

        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            if (!(value instanceof RastaTuple tuple) || tuple.items().size() != items.size()) {
                return false;
            }
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).match(tuple.items().get(i), env, bindings)) {
                    return false;
                }
            }
            return true;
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

        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            if (!(value instanceof RastaStructValue struct) || !struct.type().name().equals(typeName)) {
                return false;
            }
            for (Field field : fields) {
                if (!struct.hasField(field.name())) {
                    throw new RastaPanic("struct " + typeName + " has no field " + field.name());
                }
                if (!field.pattern().match(struct.get(field.name()), env, bindings)) {
                    return false;
                }
            }
            return true;
        }
    }

    public static final class Path extends RastaPattern {
        private final List<String> parts;
        /** null = no parentheses; empty list = empty parentheses. */
        private final List<RastaPattern> args;

        public Path(List<String> parts, List<RastaPattern> args) {
            this.parts = List.copyOf(parts);
            this.args = args == null ? null : List.copyOf(args);
        }

        @Override
        public boolean match(Object value, Env env, Map<String, Object> bindings) {
            if (parts.size() == 1) {
                String name = parts.get(0);
                if ("Err".equals(name)) {
                    if (args == null) {
                        return value instanceof RastaErr;
                    }
                    if (args.size() != 1) {
                        throw new RastaPanic("Err pattern wants 1 pattern, got " + args.size());
                    }
                    if (!(value instanceof RastaErr err)) {
                        return false;
                    }
                    return args.get(0).match(err.value(), env, bindings);
                }
                if (args != null) {
                    throw new RastaPanic("unknown pattern constructor: " + name);
                }
                Object constant;
                try {
                    constant = env.lookup(name);
                } catch (RastaPanic e) {
                    throw new RastaPanic("unbound pattern name: " + name);
                }
                return java.util.Objects.equals(constant, value);
            }
            if (parts.size() == 2) {
                String typeName = parts.get(0);
                String variantName = parts.get(1);
                if (value instanceof RastaEnumValue enumValue) {
                    if (!enumValue.type().name().equals(typeName)
                            || !enumValue.variant().equals(variantName)) {
                        return false;
                    }
                    if (args != null && !args.isEmpty()) {
                        throw new RastaPanic("enum variant pattern " + typeName + "." + variantName
                                + " takes no payload");
                    }
                    return true;
                }
                if (value instanceof RastaUnionValue unionValue) {
                    if (!unionValue.type().name().equals(typeName)
                            || !unionValue.variant().name().equals(variantName)) {
                        return false;
                    }
                    int patternArity = args == null ? 0 : args.size();
                    if (patternArity != unionValue.variant().arity()) {
                        throw new RastaPanic("pattern " + typeName + "." + variantName
                                + " wants " + unionValue.variant().arity() + " payloads, got " + patternArity);
                    }
                    List<Object> payload = unionValue.payload();
                    for (int i = 0; i < patternArity; i++) {
                        if (!args.get(i).match(payload.get(i), env, bindings)) {
                            return false;
                        }
                    }
                    return true;
                }
                return false;
            }
            throw new RastaPanic("unsupported pattern path: " + String.join(".", parts));
        }
    }
}
