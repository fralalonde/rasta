package rasta.lang;

import com.oracle.truffle.api.nodes.ControlFlowException;

/** Internal control flow for {@code break}. Never escapes an enclosing loop. */
public final class BreakSignal extends ControlFlowException {
    private static final long serialVersionUID = 1L;

}
