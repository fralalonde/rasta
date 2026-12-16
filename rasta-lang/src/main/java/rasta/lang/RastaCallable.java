package rasta.lang;

import java.util.List;

/** Callable value that accepts a dynamic argument list: Java methods, constructors, vars. */
public interface RastaCallable {

    Object call(List<Object> args, Env env);

    String name();
}
