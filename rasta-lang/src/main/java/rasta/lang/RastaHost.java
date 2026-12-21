package rasta.lang;

import java.io.IOException;

/** Small helpers shared by native host-backed Rasta values. */
public final class RastaHost {

    @FunctionalInterface
    public interface Handler {
        Object call(Object[] args);
    }

    private RastaHost() {
    }

    /** A bound native method; callArgs[0] is unused and arguments start at index 1. */
    public static RastaCallable method(String name, int arity, Handler handler) {
        return new RastaCallable() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Object call(Object[] callArgs) {
                int got = callArgs.length - 1;
                if (got != arity) {
                    throw new RastaPanic(name + " wants " + arity + " args, got " + got);
                }
                Object[] actual = java.util.Arrays.copyOfRange(callArgs, 1, callArgs.length);
                return handler.call(actual);
            }
        };
    }

    public static String text(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof String text) {
            return text;
        }
        throw new RastaPanic(method + " wants Text, got " + RastaValues.typeName(value));
    }

    public static long integer(Object[] args, int index, String method) {
        return RastaValues.asInt(args[index], method);
    }

    public static boolean bool(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new RastaPanic(method + " wants Bool, got " + RastaValues.typeName(value));
    }

    public static RastaBytes bytes(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof RastaBytes bytes) {
            return bytes;
        }
        throw new RastaPanic(method + " wants Bytes, got " + RastaValues.typeName(value));
    }

    public static RastaReader reader(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof RastaReader reader) {
            return reader;
        }
        throw new RastaPanic(method + " wants Reader, got " + RastaValues.typeName(value));
    }

    public static RastaWriter writer(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof RastaWriter writer) {
            return writer;
        }
        throw new RastaPanic(method + " wants Writer, got " + RastaValues.typeName(value));
    }

    public static RastaPath path(Object[] args, int index, String method) {
        Object value = args[index];
        if (value instanceof RastaPath path) {
            return path;
        }
        if (value instanceof String text) {
            return RastaPath.of(text);
        }
        throw new RastaPanic(method + " wants Path or Text, got " + RastaValues.typeName(value));
    }

    public static RastaErr ioError(Throwable error) {
        if (error instanceof RastaPanic panic) {
            throw panic;
        }
        IOException io = error instanceof IOException existing
                ? existing
                : new IOException(error.getMessage() == null ? error.toString() : error.getMessage(), error);
        return new RastaErr(new RastaJavaObject(io));
    }

    public static RastaErr ioError(String message) {
        return new RastaErr(new RastaJavaObject(new IOException(message)));
    }
}
