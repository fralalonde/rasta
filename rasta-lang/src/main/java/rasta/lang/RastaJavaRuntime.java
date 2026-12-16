package rasta.lang;

import com.oracle.truffle.api.exception.AbstractTruffleException;

/**
 * Unchecked Java RuntimeException escaping a foreign call. Panics by default;
 * postfix `?` catches this and turns it into an Err value.
 */
public final class RastaJavaRuntime extends AbstractTruffleException {

    private final Throwable throwable;

    public RastaJavaRuntime(Throwable throwable) {
        super(throwable.toString());
        this.throwable = throwable;
    }

    public Throwable throwable() {
        return throwable;
    }
}
