package rasta.lang.runtime;

/** Lexical slot coordinate resolved at parse/compile time. */
public record SlotRef(String name, int depth, int slot, boolean mutable, boolean resolved) {

    public static SlotRef unresolved(String name) {
        return new SlotRef(name, 0, -1, false, false);
    }
}
