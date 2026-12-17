package rasta.lang;


/** Callable value that accepts a dynamic argument array: Java methods, constructors, vars. */
public interface RastaCallable {

    Object call(Object[] args);

    String name();
}
