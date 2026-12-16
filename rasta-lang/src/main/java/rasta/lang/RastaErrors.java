package rasta.lang;

import org.graalvm.polyglot.PolyglotException;

/** CLI wording for guest failures: syntax errors vs panics. */
public final class RastaErrors {

    private RastaErrors() {
    }

    public static String format(PolyglotException e) {
        String message = e.getMessage() == null ? "panic" : e.getMessage();
        return isSyntax(message) ? "error: " + message : "panic: " + message;
    }

    private static boolean isSyntax(String message) {
        // RastaSyntaxException formats "source:line:col: reason".
        return message.matches("(?s).*?:\\d+:\\d+: .*");
    }
}
