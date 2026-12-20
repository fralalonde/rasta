package rasta.lang;

/** A Rust cdylib symbol exposed as a Rasta callable through the stable C ABI. */
public final class RastaRustFunction implements RastaCallable {

    @FunctionalInterface
    public interface Invoker {
        Object invoke(Object[] args);
    }

    private final String name;
    private final Invoker invoker;

    RastaRustFunction(String name, Invoker invoker) {
        this.name = name;
        this.invoker = invoker;
    }

    public String name() {
        return name;
    }

    @Override
    public Object call(Object[] args) {
        return invoker.invoke(args);
    }

    @Override
    public String toString() {
        return "<rust fn " + name + ">";
    }
}
