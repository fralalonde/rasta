package rasta.lang;

/** Source file plus 1-based line and column for a runtime or static diagnostic. */
public record RastaSourceLocation(String source, int line, int column) {

    public String format() {
        if (source == null || source.isEmpty()) {
            return line + ":" + column;
        }
        return source + ":" + line + ":" + column;
    }

    @Override
    public String toString() {
        return format();
    }
}
