package rasta.lang;

/** Explicit shared mutable reference cell. */
public final class RastaRef {

    private Object value;

    public RastaRef(Object value) {
        this.value = value;
    }

    public synchronized Object get() {
        return value;
    }

    public synchronized void set(Object value) {
        this.value = value;
    }

    @Override
    public String toString() {
        return "ref(" + RastaValues.display(get()) + ")";
    }
}
