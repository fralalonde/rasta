package rasta.jah.kdl;

/** Bad KDL. File, line, column, reason. Blunt. */
public final class KdlException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public KdlException(String sourceName, int line, int col, String message) {
        super(sourceName + ":" + line + ":" + col + ": " + message);
    }
}
