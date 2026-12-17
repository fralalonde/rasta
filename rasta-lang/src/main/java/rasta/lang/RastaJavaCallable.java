package rasta.lang;

import com.oracle.truffle.api.CompilerDirectives;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import rasta.lang.JavaFfi.Conversion;

/** A Java method or constructor resolved dynamically by arity and argument types. */
public final class RastaJavaCallable implements RastaCallable {

    private final Class<?> owner;
    private final Object receiver;
    private final String name;
    private final boolean constructor;
    private final Method[] methods;
    private final Constructor<?>[] constructors;
    private volatile ResolvedCall cachedCall;

    private static final class ResolvedCall {
        final MethodHandle handle;
        final Method method;
        final Constructor<?> constructor;
        final Class<?>[] parameterTypes;
        final Class<?>[] argumentTypes;
        final boolean hasReceiver;
        final int spreadCount;

        ResolvedCall(MethodHandle handle, Method method, Constructor<?> constructor,
                Class<?>[] parameterTypes, Class<?>[] argumentTypes, boolean hasReceiver) {
            this.handle = handle;
            this.method = method;
            this.constructor = constructor;
            this.parameterTypes = parameterTypes;
            this.argumentTypes = argumentTypes;
            this.hasReceiver = hasReceiver;
            this.spreadCount = parameterTypes.length + (hasReceiver ? 1 : 0);
        }

        boolean matches(Object[] rawArgs) {
            int count = rawArgs.length - 1;
            if (count != argumentTypes.length) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                if (argumentTypes[i] != signatureType(rawArgs[i + 1])) {
                    return false;
                }
            }
            return true;
        }

        Object invoke(Object receiver, Object[] rawArgs) throws Throwable {
            int count = rawArgs.length - 1;
            Object[] converted = new Object[spreadCount];
            int offset = 0;
            if (hasReceiver) {
                converted[0] = receiver;
                offset = 1;
            }
            for (int i = 0; i < count; i++) {
                if (!JavaFfi.convertInto(rawArgs[i + 1], parameterTypes[i], converted, offset + i)) {
                    throw new IllegalArgumentException("argument conversion failed");
                }
            }
            if (handle != null) {
                return spreadCount == 0 ? handle.invoke() : handle.invoke(converted);
            }
            if (constructor != null) {
                try {
                    return constructor.newInstance(converted);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
            Object[] methodArgs = hasReceiver
                    ? Arrays.copyOfRange(converted, 1, converted.length) : converted;
            try {
                return method.invoke(receiver, methodArgs);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    public RastaJavaCallable(Class<?> owner, Object receiver, String name, Method[] methods) {
        this.owner = owner;
        this.receiver = receiver;
        this.name = name;
        this.constructor = false;
        this.methods = methods;
        this.constructors = null;
    }

    public RastaJavaCallable(Class<?> owner, Constructor<?>[] constructors) {
        this.owner = owner;
        this.receiver = null;
        this.name = "new";
        this.constructor = true;
        this.methods = null;
        this.constructors = constructors;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String toString() {
        return "<fn " + name + ">";
    }

    @Override
    public Object call(Object[] rawArgs) {
        if (constructor) {
            return construct(rawArgs);
        }
        return invokeMethod(rawArgs);
    }

    private Object construct(Object[] rawArgs) {
        ResolvedCall resolved = cachedCall;
        if (resolved == null || !resolved.matches(rawArgs)) {
            resolved = resolveConstructor(rawArgs);
            cachedCall = resolved;
        }
        try {
            return JavaFfi.wrap(resolved.invoke(null, rawArgs));
        } catch (Throwable cause) {
            return JavaFfi.handleThrown(cause);
        }
    }

    private Object invokeMethod(Object[] rawArgs) {
        ResolvedCall resolved = cachedCall;
        if (resolved == null || !resolved.matches(rawArgs)) {
            resolved = resolveMethod(rawArgs);
            cachedCall = resolved;
        }
        try {
            return JavaFfi.wrap(resolved.invoke(receiver, rawArgs));
        } catch (Throwable cause) {
            return JavaFfi.handleThrown(cause);
        }
    }

    @CompilerDirectives.TruffleBoundary
    private ResolvedCall resolveConstructor(Object[] rawArgs) {
        Constructor<?> best = null;
        Class<?>[] bestTypes = null;
        int bestCost = Integer.MAX_VALUE;
        for (Constructor<?> candidate : constructors) {
            if (candidate.getParameterCount() != rawArgs.length - 1) {
                continue;
            }
            int cost = conversionCost(rawArgs, candidate.getParameterTypes());
            if (cost < bestCost) {
                bestCost = cost;
                best = candidate;
                bestTypes = candidate.getParameterTypes();
            }
        }
        if (best == null) {
            throw new RastaPanic("java: no matching constructor for " + owner.getName()
                    + " with " + (rawArgs.length - 1) + " args");
        }
        return new ResolvedCall(JavaFfi.prepareConstructorHandle(best), null, best, bestTypes,
                argumentTypes(rawArgs), false);
    }

    @CompilerDirectives.TruffleBoundary
    private ResolvedCall resolveMethod(Object[] rawArgs) {
        boolean staticContext = receiver == null;
        Method best = null;
        Class<?>[] bestTypes = null;
        int bestCost = Integer.MAX_VALUE;
        for (Method method : methods) {
            if (staticContext != Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            if (method.getParameterCount() != rawArgs.length - 1) {
                continue;
            }
            int cost = conversionCost(rawArgs, method.getParameterTypes());
            if (cost < bestCost) {
                bestCost = cost;
                best = method;
                bestTypes = method.getParameterTypes();
            }
        }
        if (best == null) {
            String target = owner.getName() + (staticContext ? "." : "#") + name;
            throw new RastaPanic("java: no matching method " + target + " with "
                    + (rawArgs.length - 1) + " args");
        }
        return new ResolvedCall(JavaFfi.prepareMethodHandle(best, staticContext), best, null,
                bestTypes, argumentTypes(rawArgs), !staticContext);
    }

    private static int conversionCost(Object[] rawArgs, Class<?>[] parameterTypes) {
        int total = 0;
        for (int i = 0; i < parameterTypes.length; i++) {
            Conversion conversion = JavaFfi.convert(rawArgs[i + 1], parameterTypes[i]);
            if (conversion == null) {
                return Integer.MAX_VALUE;
            }
            total += conversion.cost();
        }
        return total;
    }

    private static Class<?>[] argumentTypes(Object[] rawArgs) {
        Class<?>[] types = new Class<?>[rawArgs.length - 1];
        for (int i = 0; i < types.length; i++) {
            types[i] = signatureType(rawArgs[i + 1]);
        }
        return types;
    }

    private static Class<?> signatureType(Object value) {
        if (value instanceof RastaJavaObject object) {
            return object.target().getClass();
        }
        if (value instanceof RastaJavaClass classHandle) {
            return classHandle.type();
        }
        return value == null ? Object.class : value.getClass();
    }
}
