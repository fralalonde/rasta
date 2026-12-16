package rasta.lang;

/** Internal non-local return. Not a Clot. Never escapes a wuk call. */
public final class ReturnSignal extends RuntimeException {

    public final Object value;

    public ReturnSignal(Object value) {
        super(null, null, false, false);
        this.value = value;
    }
}
