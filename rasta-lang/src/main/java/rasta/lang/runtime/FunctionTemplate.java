package rasta.lang.runtime;

import com.oracle.truffle.api.CallTarget;

/** Static function or lambda body plus its direct call target. */
public record FunctionTemplate(String name, int arity, CallTarget target, boolean capturesParent) {
}
