package rasta.lang.runtime;

import rasta.lang.RastaCallable;
import rasta.lang.RastaFunction;
import rasta.lang.RastaPanic;

/** Lightweight postfix method wrapper that prepends its receiver at call time. */
public final class RastaBoundMethod implements RastaCallable {

    private final String name;
    private final RastaFunction target;
    private final Object receiver;

    public RastaBoundMethod(String name, RastaFunction target, Object receiver) {
        this.name = name;
        this.target = target;
        this.receiver = receiver;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Object call(Object[] callArgs) {
        int got = callArgs.length - 1;
        int want = target.arity() - 1;
        if (got != want) {
            throw new RastaPanic(name + " wants " + want + " args, got " + got);
        }
        Object[] all = new Object[callArgs.length + 1];
        all[1] = receiver;
        System.arraycopy(callArgs, 1, all, 2, got);
        return target.callFast(all);
    }
}
