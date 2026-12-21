package rasta.lang.parser;

import com.oracle.truffle.api.exception.AbstractTruffleException;

/** Bad syntax. Blunt message: file, line, column, what is wrong. */
public class RastaSyntaxException extends AbstractTruffleException {
    private static final long serialVersionUID = 1L;


    private final String sourceName;
    private final int line;
    private final int col;
    private final String reason;

    public RastaSyntaxException(String sourceName, int line, int col, String message) {
        super(sourceName + ":" + line + ":" + col + ": " + message);
        this.sourceName = sourceName;
        this.line = line;
        this.col = col;
        this.reason = message;
    }

    public String sourceName() {
        return sourceName;
    }

    /** 1-based line. */
    public int line() {
        return line;
    }

    /** 1-based column. */
    public int column() {
        return col;
    }

    public String reason() {
        return reason;
    }
}
