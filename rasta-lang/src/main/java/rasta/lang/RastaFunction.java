package rasta.lang;

import java.util.List;
import rasta.lang.nodes.BlockNode;

/** A wuk: closure or builtin. Immutable. Safe to share across dreads. */
public final class RastaFunction {

    @FunctionalInterface
    public interface Builtin {
        Object call(List<Object> args, Env callerEnv);
    }

    private final String name;
    private final String[] params;
    private final BlockNode body;
    private final Env closure;
    private final Builtin builtin;

    public RastaFunction(String name, String[] params, BlockNode body, Env closure) {
        this.name = name;
        this.params = params.clone();
        this.body = body;
        this.closure = closure;
        this.builtin = null;
    }

    private RastaFunction(String name, int arity, Builtin builtin) {
        this.name = name;
        this.params = new String[arity];
        for (int i = 0; i < arity; i++) {
            this.params[i] = "arg" + i;
        }
        this.body = null;
        this.closure = null;
        this.builtin = builtin;
    }

    public static RastaFunction builtin(String name, int arity, Builtin builtin) {
        return new RastaFunction(name, arity, builtin);
    }

    public String name() {
        return name;
    }

    public int arity() {
        return params.length;
    }

    public Object call(List<Object> args, Env callerEnv) {
        if (args.size() != params.length) {
            throw new RastaClot(name + " wants " + params.length + " args, got " + args.size());
        }
        if (builtin != null) {
            return builtin.call(args, callerEnv);
        }
        // Closure env is shared on purpose: captured vary bindings stay live.
        Env bodyEnv = closure.child();
        for (int i = 0; i < params.length; i++) {
            bodyEnv.declare(params[i], args.get(i), false);
        }
        try {
            return body.evalIn(bodyEnv);
        } catch (ReturnSignal signal) {
            return signal.value;
        }
    }
}
