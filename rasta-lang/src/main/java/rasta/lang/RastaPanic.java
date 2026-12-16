package rasta.lang;

import com.oracle.truffle.api.exception.AbstractTruffleException;

/**
 * A panic. Rasta errors are values ({@code Err}); defects and unchecked host
 * throwables go here and unwind to the current thread/dread's default handler.
 */
public final class RastaPanic extends AbstractTruffleException {

    public RastaPanic(String message) {
        super(message);
    }
}
