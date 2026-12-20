package rasta.lang;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.lang.debug.RastaDebugger;

/** Builtin functions. Tiny on purpose. Stdlib grows later. */
public final class Builtins {

    private static final List<String> NAMES = List.of(
            "print", "panic", "Err", "len", "ord", "succ", "pred",
            "discriminant", "reflect", "javaClass", "rustLibrary", "channel", "atomic",
            "readln", "getenv", "writeRaw", "writeErr", "writeErrLine");

    private Builtins() {
    }

    public static List<String> names() {
        return NAMES;
    }

    public static Map<String, RastaFunction> create(RastaContext context) {
        Map<String, RastaFunction> functions = new LinkedHashMap<>();
        functions.put("print", RastaFunction.builtin("print", 1, (args) -> {
            context.out().println(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("panic", RastaFunction.builtin("panic", 1, (args) -> {
            throw new RastaPanic(RastaValues.display(args[1]));
        }));

        functions.put("Err", RastaFunction.builtin("Err", 1, (args) -> {
            RastaErr error = new RastaErr(args[1]);
            RastaDebugger.error(error);
            return error;
        }));

        functions.put("len", RastaFunction.builtin("len", 1, (args) -> {
            Object value = args[1];
            if (value instanceof String s) {
                return (long) s.length();
            }
            if (value instanceof RastaTuple tuple) {
                return (long) tuple.items().size();
            }
            throw new RastaPanic("len: want Text or Tuple, got " + RastaValues.typeName(value));
        }));

        functions.put("ord", RastaFunction.builtin("ord", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                return (long) e.ordinal();
            }
            throw new RastaPanic("ord: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("succ", RastaFunction.builtin("succ", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() + 1 >= e.type().variants().size()) {
                    throw new RastaPanic("succ: " + e + " is the last " + e.type().name());
                }
                return e.type().variant(e.ordinal() + 1);
            }
            throw new RastaPanic("succ: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("pred", RastaFunction.builtin("pred", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() == 0) {
                    throw new RastaPanic("pred: " + e + " is the first " + e.type().name());
                }
                return e.type().variant(e.ordinal() - 1);
            }
            throw new RastaPanic("pred: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("discriminant", RastaFunction.builtin("discriminant", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaUnionValue union) {
                return new RastaEnumValue(union.type().tagEnum(),
                        union.variant().name(), union.variant().ordinal());
            }
            throw new RastaPanic("discriminant: want union, got " + RastaValues.typeName(value));
        }));

        functions.put("reflect", RastaFunction.builtin("reflect", 1,
                (args) -> RastaReflection.of(args[1])));

        functions.put("channel", RastaFunction.builtin("channel", 0,
                (args) -> new RastaChannel()));

        functions.put("atomic", RastaFunction.builtin("atomic", 1,
                (args) -> new RastaAtomic(RastaValues.asInt(args[1], "atomic"))));

        functions.put("writeRaw", RastaFunction.builtin("writeRaw", 1, (args) -> {
            context.out().print(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("writeErr", RastaFunction.builtin("writeErr", 1, (args) -> {
            context.err().print(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("writeErrLine", RastaFunction.builtin("writeErrLine", 1, (args) -> {
            context.err().println(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("readln", RastaFunction.builtin("readln", 0,
                (args) -> context.readLine()));

        functions.put("getenv", RastaFunction.builtin("getenv", 1, (args) -> {
            Object value = args[1];
            if (!(value instanceof String name)) {
                throw new RastaPanic("getenv: want Text, got " + RastaValues.typeName(value));
            }
            String found = System.getenv(name);
            return found == null ? RastaValues.UNIT : found;
        }));

        functions.put("javaClass", JavaFfi.javaClassFunction());
        functions.put("rustLibrary", RastaFunction.builtin("rustLibrary", 1, (args) -> {
            Object value = args[1];
            if (!(value instanceof String path)) {
                throw new RastaPanic("rustLibrary: want Text, got " + RastaValues.typeName(value));
            }
            return RastaRustLibrary.load(path);
        }));
        return functions;
    }
}
