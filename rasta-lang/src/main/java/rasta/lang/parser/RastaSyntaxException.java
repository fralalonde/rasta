package rasta.lang.parser;

import com.oracle.truffle.api.exception.AbstractTruffleException;

/** Bad syntax. Blunt message: file, line, column, what is wrong. */
public final class RastaSyntaxException extends AbstractTruffleException {

    public RastaSyntaxException(String sourceName, int line, int col, String message) {
        super(sourceName + ":" + line + ":" + col + ": " + message);
    }
}
