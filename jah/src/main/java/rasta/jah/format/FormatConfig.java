package rasta.jah.format;

import java.util.Locale;

/** Formatting options for {@code jah format}. Defaults are four spaces and 100 columns. */
public final class FormatConfig {

    private int indentWidth = 4;
    private int maxWidth = 100;
    private boolean trailingNewline = true;
    private int maxBlankLines = 1;
    private String newline = "\n";

    public FormatConfig() {
    }

    public FormatConfig copy() {
        FormatConfig copy = new FormatConfig();
        copy.indentWidth = indentWidth;
        copy.maxWidth = maxWidth;
        copy.trailingNewline = trailingNewline;
        copy.maxBlankLines = maxBlankLines;
        copy.newline = newline;
        return copy;
    }

    public int indentWidth() {
        return indentWidth;
    }

    public int maxWidth() {
        return maxWidth;
    }

    public boolean trailingNewline() {
        return trailingNewline;
    }

    public int maxBlankLines() {
        return maxBlankLines;
    }

    public String newline() {
        return newline;
    }

    public void set(String rawKey, String rawValue) {
        String key = normalize(rawKey);
        String value = rawValue.trim();
        switch (key) {
            case "indent", "indent-width", "indentwidth", "tab-width" ->
                    indentWidth = integer(key, value, 1, 16);
            case "max-width", "maxwidth", "line-width", "linewidth", "width" ->
                    maxWidth = integer(key, value, 20, 1000);
            case "newline", "line-ending", "lineending" -> newline = newline(key, value);
            case "trailing-newline", "trailingnewline", "final-newline" ->
                    trailingNewline = bool(key, value);
            case "max-blank-lines", "maxblanklines", "blank-lines" ->
                    maxBlankLines = integer(key, value, 0, 5);
            default -> throw new IllegalArgumentException("unknown format option: " + rawKey);
        }
    }

    private static String normalize(String rawKey) {
        return rawKey.toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static int integer(String key, String value, int min, int max) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < min || parsed > max) {
                throw new IllegalArgumentException(
                        key + " wants " + min + ".." + max + ", got " + value);
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    key + " wants an integer in " + min + ".." + max + ", got '" + value + "'");
        }
    }

    private static boolean bool(String key, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.equals("true") || lower.equals("yes") || lower.equals("on")
                || lower.equals("1")) {
            return true;
        }
        if (lower.equals("false") || lower.equals("no") || lower.equals("off")
                || lower.equals("0")) {
            return false;
        }
        throw new IllegalArgumentException(
                key + " wants true or false, got '" + value + "'");
    }

    private static String newline(String key, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.equals("lf") || lower.equals("unix") || lower.equals("\\n")) {
            return "\n";
        }
        if (lower.equals("crlf") || lower.equals("windows") || lower.equals("dos")
                || lower.equals("\\r\\n")) {
            return "\r\n";
        }
        throw new IllegalArgumentException(
                key + " wants lf or crlf, got '" + value + "'");
    }

    @Override
    public String toString() {
        return "FormatConfig[indentWidth=" + indentWidth + ", maxWidth=" + maxWidth
                + ", newline=" + (newline.equals("\r\n") ? "crlf" : "lf")
                + ", trailingNewline=" + trailingNewline
                + ", maxBlankLines=" + maxBlankLines + "]";
    }
}
