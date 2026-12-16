package rasta.lang;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;

/** Java FFI bridge. Public methods/constructors/fields via reflection. */
public final class JavaFfi {

    private JavaFfi() {
    }

    record Conversion(Object value, int cost) {
    }

    public static void install(Env env) {
        env.declare("javaClass", RastaFunction.builtin("javaClass", 1, (args, caller) -> {
            Object value = args.get(0);
            if (!(value instanceof String name)) {
                throw new RastaPanic("javaClass: want Text, got " + RastaValues.typeName(value));
            }
            try {
                return new RastaJavaClass(Class.forName(name));
            } catch (ClassNotFoundException e) {
                throw new RastaPanic("javaClass: not found: " + name);
            }
        }), false);
    }

    /** Member access on a Java class handle: static fields, constructors, static methods. */
    public static Object member(RastaJavaClass classHandle, String name) {
        Class<?> type = classHandle.type();
        if ("new".equals(name)) {
            return new RastaJavaCallable(type, null, "new", true);
        }
        try {
            Field field = type.getField(name);
            if (Modifier.isStatic(field.getModifiers())) {
                return wrap(field.get(null));
            }
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
            // Fall through to method lookup.
        }
        if (hasMethod(type, name, true)) {
            return new RastaJavaCallable(type, null, name, false);
        }
        return null;
    }

    /** Member access on a Java object: public fields first, then instance methods. */
    public static Object member(RastaJavaObject object, String name) {
        Object target = object.target();
        Class<?> type = target.getClass();
        try {
            Field field = type.getField(name);
            if (!Modifier.isStatic(field.getModifiers())) {
                return wrap(field.get(target));
            }
            return wrap(field.get(null));
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
            // Fall through to method lookup.
        }
        if (hasMethod(type, name, false)) {
            return new RastaJavaCallable(type, target, name, false);
        }
        return null;
    }

    private static boolean hasMethod(Class<?> type, String name, boolean staticOnly) {
        for (java.lang.reflect.Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && (!staticOnly || Modifier.isStatic(method.getModifiers()))) {
                return true;
            }
        }
        return false;
    }

    static Object wrap(Object value) {
        if (value == null) {
            return RastaValues.UNIT;
        }
        if (value instanceof Boolean || value instanceof String
                || value instanceof Long || value instanceof Double) {
            return value;
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer) {
            return ((Number) value).longValue();
        }
        if (value instanceof Float) {
            return ((Float) value).doubleValue();
        }
        if (value instanceof Character c) {
            return String.valueOf(c);
        }
        return new RastaJavaObject(value);
    }

    static Object handleTarget(InvocationTargetException exception) {
        Throwable cause = exception.getCause();
        if (cause instanceof RuntimeException runtime) {
            throw new RastaJavaRuntime(runtime);
        }
        if (cause instanceof Error error) {
            throw new RastaPanic(error.toString());
        }
        if (cause instanceof Exception checked) {
            return new RastaErr(new RastaJavaObject(checked));
        }
        throw new RastaPanic(String.valueOf(cause));
    }

    static Conversion convert(Object arg, Class<?> target) {
        if (arg instanceof Long l) {
            if (target == long.class || target == Long.class) {
                return new Conversion(l, 0);
            }
            if (target == int.class || target == Integer.class) {
                return new Conversion(l.intValue(), 1);
            }
            if (target == short.class || target == Short.class) {
                return new Conversion(l.shortValue(), 2);
            }
            if (target == byte.class || target == Byte.class) {
                return new Conversion(l.byteValue(), 3);
            }
            if (target == double.class || target == Double.class) {
                return new Conversion(l.doubleValue(), 3);
            }
            if (target == float.class || target == Float.class) {
                return new Conversion(l.floatValue(), 4);
            }
            if (target == Object.class) {
                return new Conversion(l, 2);
            }
            if (!target.isPrimitive() && target.isInstance(l)) {
                return new Conversion(l, 1);
            }
            return null;
        }
        if (arg instanceof Double d) {
            if (target == double.class || target == Double.class) {
                return new Conversion(d, 0);
            }
            if (target == float.class || target == Float.class) {
                return new Conversion(d.floatValue(), 1);
            }
            if (target == Object.class) {
                return new Conversion(d, 2);
            }
            if (!target.isPrimitive() && target.isInstance(d)) {
                return new Conversion(d, 1);
            }
            return null;
        }
        if (arg instanceof Boolean b) {
            if (target == boolean.class || target == Boolean.class) {
                return new Conversion(b, 0);
            }
            if (target == Object.class) {
                return new Conversion(b, 2);
            }
            if (!target.isPrimitive() && target.isInstance(b)) {
                return new Conversion(b, 1);
            }
            return null;
        }
        if (arg instanceof String s) {
            if (target == String.class) {
                return new Conversion(s, 0);
            }
            if (target == CharSequence.class) {
                return new Conversion(s, 1);
            }
            if (target == Object.class) {
                return new Conversion(s, 2);
            }
            if (!target.isPrimitive() && target.isInstance(s)) {
                return new Conversion(s, 1);
            }
            return null;
        }
        if (arg instanceof RastaJavaObject object) {
            Object raw = object.target();
            if (target == Object.class) {
                return new Conversion(raw, 2);
            }
            if (!target.isPrimitive() && target.isInstance(raw)) {
                return new Conversion(raw, 0);
            }
            return null;
        }
        if (arg instanceof RastaJavaClass classHandle) {
            Class<?> raw = classHandle.type();
            if (target == Class.class) {
                return new Conversion(raw, 0);
            }
            if (target == Object.class) {
                return new Conversion(raw, 2);
            }
            if (!target.isPrimitive() && target.isInstance(raw)) {
                return new Conversion(raw, 1);
            }
            return null;
        }
        if (arg == RastaValues.UNIT) {
            if (target.isPrimitive()) {
                return null;
            }
            return new Conversion(null, 5);
        }
        return null;
    }
}
