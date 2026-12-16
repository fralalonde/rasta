package rasta.lang;

/** Builtin functions. Tiny on purpose. Stdlib grows later. */
public final class Builtins {

    private Builtins() {
    }

    public static void install(Env env) {
        env.declare("print", RastaFunction.builtin("print", 1, (args, caller) -> {
            caller.context().out().println(RastaValues.display(args.get(0)));
            return RastaValues.UNIT;
        }), false);

        env.declare("panic", RastaFunction.builtin("panic", 1, (args, caller) -> {
            throw new RastaPanic(RastaValues.display(args.get(0)));
        }), false);

        env.declare("Err", RastaFunction.builtin("Err", 1,
                (args, caller) -> new RastaErr(args.get(0))), false);

        env.declare("len", RastaFunction.builtin("len", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof String s) {
                return (long) s.length();
            }
            if (value instanceof RastaTuple tuple) {
                return (long) tuple.items().size();
            }
            throw new RastaPanic("len: want Text or Tuple, got " + RastaValues.typeName(value));
        }), false);

        env.declare("ord", RastaFunction.builtin("ord", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                return (long) e.ordinal();
            }
            throw new RastaPanic("ord: want enum, got " + RastaValues.typeName(value));
        }), false);

        env.declare("succ", RastaFunction.builtin("succ", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() + 1 >= e.type().variants().size()) {
                    throw new RastaPanic("succ: " + e + " is the last " + e.type().name());
                }
                return e.type().variant(e.ordinal() + 1);
            }
            throw new RastaPanic("succ: want enum, got " + RastaValues.typeName(value));
        }), false);

        env.declare("pred", RastaFunction.builtin("pred", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() == 0) {
                    throw new RastaPanic("pred: " + e + " is the first " + e.type().name());
                }
                return e.type().variant(e.ordinal() - 1);
            }
            throw new RastaPanic("pred: want enum, got " + RastaValues.typeName(value));
        }), false);

        env.declare("discriminant", RastaFunction.builtin("discriminant", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaUnionValue union) {
                return new RastaEnumValue(union.type().tagEnum(),
                        union.variant().name(), union.variant().ordinal());
            }
            throw new RastaPanic("discriminant: want union, got " + RastaValues.typeName(value));
        }), false);

        env.declare("reflect", RastaFunction.builtin("reflect", 1,
                (args, caller) -> RastaReflection.of(args.get(0))), false);

        JavaFfi.install(env);
    }
}
