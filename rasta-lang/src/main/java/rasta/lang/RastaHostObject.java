package rasta.lang;

/** A native value that exposes properties or bound methods by name. */
public interface RastaHostObject {
    /** Return a property value or RastaCallable method, or null when unknown. */
    Object member(String name);
}
