package rasta.lang.types;

import rasta.lang.parser.RastaSyntaxException;

/** Static type error. Carries source span and a blunt, helpful reason. */
public final class RastaTypeException extends RastaSyntaxException {
    private static final long serialVersionUID = 1L;


    public RastaTypeException(String sourceName, int line, int col, String message) {
        super(sourceName, line, col, message);
    }
}
