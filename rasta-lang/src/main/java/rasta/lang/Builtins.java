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
            throw new RastaClot("len: want Text, got " + RastaValues.typeName(value));
        }), false);
    }
}
