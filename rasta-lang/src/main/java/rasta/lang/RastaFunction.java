package rasta.lang;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.frame.MaterializedFrame;

/** A fn: closure with a direct CallTarget or a builtin. Immutable and shareable. */
public final class RastaFunction {

    @FunctionalInterface
    public interface Builtin {
        Object call(Object[] args);
    }

    private final String name;
    private final int arity;
    private final CallTarget callTarget;
    private final MaterializedFrame capturedFrame;
    private final Builtin builtin;

    public RastaFunction(String name, int arity, CallTarget callTarget, MaterializedFrame capturedFrame) {
        this.name = name;
        this.arity = arity;
        this.callTarget = callTarget;
        this.capturedFrame = capturedFrame;
        this.builtin = null;
    }

    private RastaFunction(String name, int arity, Builtin builtin) {
        this.name = name;
        this.arity = arity;
        this.callTarget = null;
        this.capturedFrame = null;
        this.builtin = builtin;
    }

    public static RastaFunction builtin(String name, int arity, Builtin builtin) {
        return new RastaFunction(name, arity, builtin);
    }

    public String name() {
        return name;
    }

    public int arity() {
        return arity;
    }

    public boolean isClosure() {
        return callTarget != null;
    }

    public boolean isBuiltin() {
        return builtin != null;
    }

    public CallTarget callTarget() {
        return callTarget;
    }

    public MaterializedFrame capturedFrame() {
        return capturedFrame;
    }

    public Object callBuiltin(Object[] callArgs) {
        checkArity(callArgs.length - 1);
        return builtin.call(callArgs);
    }

    public void checkArity(int got) {
        if (got != arity) {
            throw new RastaPanic(name + " wants " + arity + " args, got " + got);
        }
    }

    public Object callFast(Object[] callArgs) {
        checkArity(callArgs.length - 1);
        if (callTarget != null) {
            callArgs[0] = capturedFrame;
            return callTarget.call(callArgs);
        }
        return builtin.call(callArgs);
    }
}
