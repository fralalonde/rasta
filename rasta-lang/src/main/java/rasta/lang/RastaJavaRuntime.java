package rasta.lang;

/**
 * Unchecked Java RuntimeException escaping a foreign call. Panics by default;
 * postfix `?` catches this and turns it into an Err value.
 */
public final class RastaJavaRuntime extends RastaPanic {
    private static final long serialVersionUID = 1L;


    private final Throwable throwable;

    public RastaJavaRuntime(Throwable throwable) {
        super(throwable.toString(), null);
        this.throwable = throwable;
    }

    public Throwable throwable() {
        return throwable;
    }
}
