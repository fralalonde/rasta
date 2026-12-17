package rasta.lang;


/** Shared invocation path for builtins, bound methods, and foreign callables. */
public final class RastaCaller {

    private RastaCaller() {
    }

    public static Object invoke(Object callee, Object[] args) {
        if (callee instanceof RastaFunction fn) {
            return fn.callFast(args);
        }
        if (callee instanceof RastaCallable callable) {
            return callable.call(args);
        }
        throw new RastaPanic("not a fn: " + RastaValues.display(callee));
    }
}
