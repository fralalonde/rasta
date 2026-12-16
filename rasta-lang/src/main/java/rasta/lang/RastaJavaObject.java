package rasta.lang;

/** Wrapped Java object instance (or Throwable payload). */
public record RastaJavaObject(Object target) {

    @Override
    public String toString() {
        return String.valueOf(target);
    }
}
