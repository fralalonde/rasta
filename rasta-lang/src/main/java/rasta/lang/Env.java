package rasta.lang;

import java.util.HashMap;
import java.util.Map;

/**
 * Lexical environment. Bootstrap v0 uses maps instead of Truffle frames.
 * Snapshot copies the chain for dreads: no shared mutable bindings between
 * parent and child dread.
 */
public final class Env {

    public static final class Binding {
        Object value;
        final boolean mutable;

        Binding(Object value, boolean mutable) {
            this.value = value;
            this.mutable = mutable;
        }
    }

    private final Env parent;
    private final RastaContext context;
    private final Map<String, Binding> bindings = new HashMap<>();

    public Env(RastaContext context) {
        this(null, context);
    }

    private Env(Env parent, RastaContext context) {
        this.parent = parent;
        this.context = context;
    }

    public RastaContext context() {
        return context;
    }

    public Env child() {
        return new Env(this, context);
    }

    public void declare(String name, Object value, boolean mutable) {
        bindings.put(name, new Binding(value, mutable));
    }

    public boolean isDeclaredHere(String name) {
        return bindings.containsKey(name);
    }

    public Object lookup(String name) {
        Binding b = find(name);
        if (b == null) {
            throw new RastaPanic("unbound: " + name);
        }
        return b.value;
    }

    public Object lookupOrNull(String name) {
        Binding b = find(name);
        return b == null ? null : b.value;
    }

    public void assign(String name, Object value) {
        Binding b = find(name);
        if (b == null) {
            throw new RastaPanic("assign to unbound: " + name);
        }
        if (!b.mutable) {
            throw new RastaPanic(name + " is immutable (let). Use mut to make it movable.");
        }
        b.value = value;
    }

    private Binding find(String name) {
        Env e = this;
        while (e != null) {
            Binding b = e.bindings.get(name);
            if (b != null) {
                return b;
            }
            e = e.parent;
        }
        return null;
    }

    /** Deep-copy the binding chain. Values are shared (immutable by convention). */
    public Env snapshot() {
        Env parentCopy = parent == null ? null : parent.snapshot();
        Env copy = new Env(parentCopy, context);
        for (Map.Entry<String, Binding> entry : bindings.entrySet()) {
            Binding b = entry.getValue();
            copy.bindings.put(entry.getKey(), new Binding(b.value, b.mutable));
        }
        return copy;
    }
}
