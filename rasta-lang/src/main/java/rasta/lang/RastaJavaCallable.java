package rasta.lang;

import com.oracle.truffle.api.CompilerDirectives;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import rasta.lang.JavaFfi.Conversion;

/** A Java method or constructor resolved dynamically by arity and argument types. */
public final class RastaJavaCallable implements RastaCallable {

    private final Class<?> owner;
    private final Object receiver;
    private final String name;
    private final boolean constructor;
    private final Method[] methods;
    private final Constructor<?>[] constructors;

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
        Object[] args = new Object[rawArgs.length - 1];
        System.arraycopy(rawArgs, 1, args, 0, args.length);
        if (constructor) {
            return construct(args);
        }
        return invokeMethod(args);
    }

    @CompilerDirectives.TruffleBoundary
    private Object construct(Object[] args) {
        Constructor<?> best = null;
        Object[] bestArgs = null;
        int bestCost = Integer.MAX_VALUE;
        for (Constructor<?> constructorCtor : constructors) {
            if (constructorCtor.getParameterCount() != args.length) {
                continue;
            }
            Conversion[] conversions = convertArgs(args, constructorCtor.getParameterTypes());
            if (conversions == null) {
                continue;
            }
            int cost = totalCost(conversions);
            if (cost < bestCost) {
                bestCost = cost;
                best = constructorCtor;
                bestArgs = values(conversions);
            }
        }
        if (best == null) {
            throw new RastaPanic("java: no matching constructor for " + owner.getName()
                    + " with " + args.length + " args");
        }
        try {
            return JavaFfi.wrap(best.newInstance(bestArgs));
        } catch (InvocationTargetException e) {
            return JavaFfi.handleTarget(e);
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            throw new RastaPanic("java: constructor " + owner.getName() + " failed: " + e.getMessage());
        }
    }

    @CompilerDirectives.TruffleBoundary
    private Object invokeMethod(Object[] args) {
        boolean staticContext = receiver == null;
        Method best = null;
        Object[] bestArgs = null;
        int bestCost = Integer.MAX_VALUE;
        for (Method method : methods) {
            if (staticContext != Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            if (method.getParameterCount() != args.length) {
                continue;
            }
            Conversion[] conversions = convertArgs(args, method.getParameterTypes());
            if (conversions == null) {
                continue;
            }
            int cost = totalCost(conversions);
            if (cost < bestCost) {
                bestCost = cost;
                best = method;
                bestArgs = values(conversions);
            }
        }
        if (best == null) {
            String target = owner.getName() + (staticContext ? "." : "#") + name;
            throw new RastaPanic("java: no matching method " + target + " with " + args.length + " args");
        }
        try {
            return JavaFfi.wrap(best.invoke(staticContext ? null : receiver, bestArgs));
        } catch (InvocationTargetException e) {
            return JavaFfi.handleTarget(e);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new RastaPanic("java: method " + owner.getName() + "." + name + " failed: " + e.getMessage());
        }
    }

    private static Conversion[] convertArgs(Object[] args, Class<?>[] parameterTypes) {
        Conversion[] result = new Conversion[args.length];
        for (int i = 0; i < args.length; i++) {
            Conversion conversion = JavaFfi.convert(args[i], parameterTypes[i]);
            if (conversion == null) {
                return null;
            }
            result[i] = conversion;
        }
        return result;
    }

    private static int totalCost(Conversion[] conversions) {
        int total = 0;
        for (Conversion conversion : conversions) {
            total += conversion.cost();
        }
        return total;
    }

    private static Object[] values(Conversion[] conversions) {
        Object[] values = new Object[conversions.length];
        for (int i = 0; i < conversions.length; i++) {
            values[i] = conversions[i].value();
        }
        return values;
    }
}
