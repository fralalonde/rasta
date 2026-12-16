package rasta.lang;

/** Handle to a Java class obtained from {@code javaClass("...")}. */
public record RastaJavaClass(Class<?> type) {

    @Override
    public String toString() {
        return "javaClass(" + type.getName() + ")";
    }
}
