package rasta.lang;

import com.oracle.truffle.api.nodes.ControlFlowException;

/** Internal non-local return. Never escapes a fn call. */
public final class ReturnSignal extends ControlFlowException {
    private static final long serialVersionUID = 1L;


    public final transient Object value;

    public ReturnSignal(Object value) {
        this.value = value;
    }
}
