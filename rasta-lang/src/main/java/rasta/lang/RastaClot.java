package rasta.lang;

import com.oracle.truffle.api.exception.AbstractTruffleException;

/**
 * A Clot. Rasta has no exceptions-as-control-flow fashion show: errors are
 * Clots. Raise one with {@code bleed}; catch one with {@code clot { } catch e { }}.
 */
public final class RastaClot extends AbstractTruffleException {

    public RastaClot(String message) {
        super(message);
    }

    public static RastaClot type(String message) {
        return new RastaClot(message);
    }
}
