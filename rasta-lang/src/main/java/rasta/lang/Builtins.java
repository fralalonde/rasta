package rasta.lang;

/** Builtin wuks. Tiny on purpose. Stdlib grows later. */
public final class Builtins {

    private Builtins() {
    }

    public static void install(Env env) {
        env.declare("print", RastaFunction.builtin("print", 1, (args, caller) -> {
            caller.context().out().println(RastaValues.display(args.get(0)));
            return RastaValues.NADA;
        }), false);

        env.declare("len", RastaFunction.builtin("len", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof String s) {
                return (long) s.length();
            }
            if (value instanceof RastaTuple tuple) {
                return (long) tuple.items().size();
            }
            throw new RastaClot("len: want Text or Tuple, got " + RastaValues.typeName(value));
        }), false);

        env.declare("ord", RastaFunction.builtin("ord", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                return (long) e.ordinal();
            }
            throw new RastaClot("ord: want enum, got " + RastaValues.typeName(value));
        }), false);

        env.declare("succ", RastaFunction.builtin("succ", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() + 1 >= e.type().variants().size()) {
                    throw new RastaClot("succ: " + e + " is the last " + e.type().name());
                }
                return e.type().variant(e.ordinal() + 1);
            }
            throw new RastaClot("succ: want enum, got " + RastaValues.typeName(value));
        }), false);

        env.declare("pred", RastaFunction.builtin("pred", 1, (args, caller) -> {
            Object value = args.get(0);
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() == 0) {
                    throw new RastaClot("pred: " + e + " is the first " + e.type().name());
                }
                return e.type().variant(e.ordinal() - 1);
            }
            throw new RastaClot("pred: want enum, got " + RastaValues.typeName(value));
        }), false);
    }
}
