package rasta.jah.kdl;

/** Bad KDL. File, line, column, reason. Blunt. */
public final class KdlException extends RuntimeException {

    public KdlException(String sourceName, int line, int col, String message) {
        super(sourceName + ":" + line + ":" + col + ": " + message);
    }
}
