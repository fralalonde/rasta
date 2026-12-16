package rasta.lang;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import rasta.lang.JavaFfi.Conversion;

/** A Java method or constructor resolved dynamically by arity and argument types. */
public final class RastaJavaCallable implements RastaCallable {

    private final Class<?> owner;
    private final Object receiver;
    private final String name;
    private final boolean constructor;

    public RastaJavaCallable(Class<?> owner, Object receiver, String name, boolean constructor) {
        this.owner = owner;
        this.receiver = receiver;
        this.name = name;
        this.constructor = constructor;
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
    public Object call(List<Object> args, Env env) {
        if (constructor) {
            return construct(args);
        }
        return invokeMethod(args);
    }

    private Object construct(List<Object> args) {
        Constructor<?> best = null;
        Object[] bestArgs = null;
        int bestCost = Integer.MAX_VALUE;
        for (Constructor<?> constructorCtor : owner.getConstructors()) {
            if (constructorCtor.getParameterCount() != args.size()) {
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
                    + " with " + args.size() + " args");
        }
        try {
            return JavaFfi.wrap(best.newInstance(bestArgs));
        } catch (InvocationTargetException e) {
            return JavaFfi.handleTarget(e);
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            throw new RastaPanic("java: constructor " + owner.getName() + " failed: " + e.getMessage());
        }
    }

    private Object invokeMethod(List<Object> args) {
        boolean staticContext = receiver == null;
        Method best = null;
        Object[] bestArgs = null;
        int bestCost = Integer.MAX_VALUE;
        for (Method method : owner.getMethods()) {
            if (!method.getName().equals(name)) {
                continue;
            }
            if (staticContext != Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            if (method.getParameterCount() != args.size()) {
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
            throw new RastaPanic("java: no matching method " + target + " with " + args.size() + " args");
        }
        try {
            return JavaFfi.wrap(best.invoke(staticContext ? null : receiver, bestArgs));
        } catch (InvocationTargetException e) {
            return JavaFfi.handleTarget(e);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new RastaPanic("java: method " + owner.getName() + "." + name + " failed: " + e.getMessage());
        }
    }

    private static Conversion[] convertArgs(List<Object> args, Class<?>[] parameterTypes) {
        Conversion[] result = new Conversion[args.size()];
        for (int i = 0; i < args.size(); i++) {
            Conversion conversion = JavaFfi.convert(args.get(i), parameterTypes[i]);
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
