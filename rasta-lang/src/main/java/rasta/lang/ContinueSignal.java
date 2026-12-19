package rasta.lang;

import com.oracle.truffle.api.nodes.ControlFlowException;

/** Internal control flow for {@code continue}. Never escapes an enclosing loop. */
public final class ContinueSignal extends ControlFlowException {
}
