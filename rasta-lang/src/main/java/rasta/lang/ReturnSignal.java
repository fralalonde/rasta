package rasta.lang;

import com.oracle.truffle.api.nodes.ControlFlowException;

/** Internal non-local return. Never escapes a fn call. */
public final class ReturnSignal extends ControlFlowException {

    public final Object value;

    public ReturnSignal(Object value) {
        this.value = value;
    }
}
