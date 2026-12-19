package rasta.lang;

import com.oracle.truffle.api.nodes.ControlFlowException;

/** Internal error propagation for {@code try expr}; never escapes a fn call. */
public final class TrySignal extends ControlFlowException {

    public final Object error;

    public TrySignal(Object error) {
        this.error = error;
    }
}
