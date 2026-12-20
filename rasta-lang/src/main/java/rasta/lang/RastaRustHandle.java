package rasta.lang;

/** Owned opaque handle returned by a Rust cdylib through the stable Rust FFI ABI. */
public final class RastaRustHandle {

    private final RastaRustLibrary library;
    private final long id;
    private volatile boolean released;

    RastaRustHandle(RastaRustLibrary library, long id) {
        this.library = library;
        this.id = id;
    }

    public RastaRustLibrary library() {
        return library;
    }

    public long id() {
        return id;
    }

    public boolean isReleased() {
        return released;
    }

    /** Explicitly releases the native handle. Returns false when already released. */
    public synchronized boolean release() {
        if (released) {
            return false;
        }
        library.dropHandle(id);
        released = true;
        return true;
    }

    @Override
    public String toString() {
        return released ? "rustHandle#" + id + "(released)" : "rustHandle#" + id;
    }
}
