package rasta.lang;

import com.oracle.truffle.api.CompilerDirectives;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.annotation.Annotation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

/** Java FFI bridge. Public methods/constructors/fields via reflection. */
public final class JavaFfi {

    private JavaFfi() {
    }

    record Conversion(Object value, int cost) {
    }

    @CompilerDirectives.TruffleBoundary
    public static RastaFunction javaClassFunction() {
        return RastaFunction.builtin("javaClass", 1, (args) -> {
            Object value = args[1];
            if (!(value instanceof String name)) {
                throw new RastaPanic("javaClass: want Text, got " + RastaValues.typeName(value));
            }
            try {
                return new RastaJavaClass(Class.forName(name));
            } catch (ClassNotFoundException e) {
                throw new RastaPanic("javaClass: not found: " + name);
            }
        });
    }

    private record ClassMember(Field field, Method[] methods) {
    }

    private record ObjectMember(Field field, Method[] methods) {
    }

    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ClassMember>> CLASS_MEMBERS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ObjectMember>> OBJECT_MEMBERS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Constructor<?>[]> CONSTRUCTORS =
            new ConcurrentHashMap<>();

    /** Member access on a Java class handle: static fields, constructors, static methods. */
    @CompilerDirectives.TruffleBoundary
    public static Object member(RastaJavaClass classHandle, String name) {
        Class<?> type = classHandle.type();
        if ("new".equals(name)) {
            return new RastaJavaCallable(type, CONSTRUCTORS.computeIfAbsent(type, Class::getConstructors));
        }
        ClassMember member = classMember(type, name);
        if (member == null) {
            return null;
        }
        if (member.field() != null) {
            try {
                return wrap(member.field().get(null));
            } catch (IllegalAccessException ignored) {
                // Fall through to method lookup.
            }
        }
        if (member.methods() != null && member.methods().length > 0) {
            return new RastaJavaCallable(type, null, name, member.methods());
        }
        return null;
    }

    /** Member access on a Java object: public fields first, then instance methods. */
    @CompilerDirectives.TruffleBoundary
    public static Object member(RastaJavaObject object, String name) {
        Object target = object.target();
        Class<?> type = target.getClass();
        ObjectMember member = objectMember(type, name);
        if (member == null) {
            return null;
        }
        if (member.field() != null) {
            try {
                Object value = Modifier.isStatic(member.field().getModifiers())
                        ? member.field().get(null) : member.field().get(target);
                return wrap(value);
            } catch (IllegalAccessException ignored) {
                // Fall through to method lookup.
            }
        }
        if (member.methods() != null && member.methods().length > 0) {
            return new RastaJavaCallable(type, target, name, member.methods());
        }
        return null;
    }

    private static ClassMember classMember(Class<?> type, String name) {
        ConcurrentHashMap<String, ClassMember> cached = CLASS_MEMBERS.computeIfAbsent(type,
                ignored -> new ConcurrentHashMap<>());
        ClassMember member = cached.get(name);
        if (member == null) {
            member = buildClassMember(type, name);
            if (member != null) {
                cached.putIfAbsent(name, member);
            }
        }
        return member;
    }

    private static ObjectMember objectMember(Class<?> type, String name) {
        ConcurrentHashMap<String, ObjectMember> cached = OBJECT_MEMBERS.computeIfAbsent(type,
                ignored -> new ConcurrentHashMap<>());
        ObjectMember member = cached.get(name);
        if (member == null) {
            member = buildObjectMember(type, name);
            if (member != null) {
                cached.putIfAbsent(name, member);
            }
        }
        return member;
    }

    private static ClassMember buildClassMember(Class<?> type, String name) {
        Field field = null;
        try {
            Field candidate = type.getField(name);
            if (Modifier.isStatic(candidate.getModifiers())) {
                field = candidate;
            }
        } catch (NoSuchFieldException ignored) {
            // Method lookup below.
        }
        if (field != null) {
            return new ClassMember(field, null);
        }
        ArrayList<Method> methods = new ArrayList<>();
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers())) {
                methods.add(method);
            }
        }
        return methods.isEmpty() ? null : new ClassMember(null, methods.toArray(new Method[0]));
    }

    private static ObjectMember buildObjectMember(Class<?> type, String name) {
        try {
            return new ObjectMember(type.getField(name), null);
        } catch (NoSuchFieldException ignored) {
            // Method lookup below.
        }
        ArrayList<Method> methods = new ArrayList<>();
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)) {
                methods.add(method);
            }
        }
        return methods.isEmpty() ? null : new ObjectMember(null, methods.toArray(new Method[0]));
    }

    @CompilerDirectives.TruffleBoundary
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

    @CompilerDirectives.TruffleBoundary
    static Object handleTarget(InvocationTargetException exception) {
        return handleThrown(exception.getCause());
    }

    static Object handleThrown(Throwable cause) {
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

    private static boolean isCallerSensitive(Method method) {
        try {
            for (Annotation annotation : method.getDeclaredAnnotations()) {
                if (annotation.annotationType().getName().equals("jdk.internal.reflect.CallerSensitive")) {
                    return true;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // If annotation metadata is unavailable, prefer the reflection fallback.
            return true;
        }
        return false;
    }

    static MethodHandle prepareMethodHandle(Method method, boolean staticContext) {
        if (isCallerSensitive(method)) {
            return null;
        }
        try {
            MethodHandle raw = MethodHandles.publicLookup().unreflect(method);
            MethodHandle typed = raw.asType(raw.type().generic());
            int spreadCount = method.getParameterCount() + (staticContext ? 0 : 1);
            return spreadCount == 0 ? typed : typed.asSpreader(Object[].class, spreadCount);
        } catch (IllegalAccessException | RuntimeException e) {
            // Caller-sensitive methods (for example Class.forName) stay on reflection.
            return null;
        }
    }

    static MethodHandle prepareConstructorHandle(Constructor<?> constructor) {
        try {
            MethodHandle raw = MethodHandles.publicLookup().unreflectConstructor(constructor);
            MethodHandle typed = raw.asType(raw.type().generic());
            int spreadCount = constructor.getParameterCount();
            return spreadCount == 0 ? typed : typed.asSpreader(Object[].class, spreadCount);
        } catch (IllegalAccessException | RuntimeException e) {
            return null;
        }
    }

    /** Converts one value into target array slot without allocating Conversion wrappers. */
    static boolean convertInto(Object arg, Class<?> target, Object[] out, int index) {
        if (arg instanceof Long l) {
            if (target == long.class || target == Long.class) {
                out[index] = l;
                return true;
            }
            if (target == int.class || target == Integer.class) {
                out[index] = l.intValue();
                return true;
            }
            if (target == short.class || target == Short.class) {
                out[index] = l.shortValue();
                return true;
            }
            if (target == byte.class || target == Byte.class) {
                out[index] = l.byteValue();
                return true;
            }
            if (target == double.class || target == Double.class) {
                out[index] = l.doubleValue();
                return true;
            }
            if (target == float.class || target == Float.class) {
                out[index] = l.floatValue();
                return true;
            }
            if (target == Object.class || (!target.isPrimitive() && target.isInstance(l))) {
                out[index] = l;
                return true;
            }
            return false;
        }
        if (arg instanceof Double d) {
            if (target == double.class || target == Double.class) {
                out[index] = d;
                return true;
            }
            if (target == float.class || target == Float.class) {
                out[index] = d.floatValue();
                return true;
            }
            if (target == Object.class || (!target.isPrimitive() && target.isInstance(d))) {
                out[index] = d;
                return true;
            }
            return false;
        }
        if (arg instanceof Boolean b) {
            if (target == boolean.class || target == Boolean.class) {
                out[index] = b;
                return true;
            }
            if (target == Object.class || (!target.isPrimitive() && target.isInstance(b))) {
                out[index] = b;
                return true;
            }
            return false;
        }
        if (arg instanceof String s) {
            if (target == String.class || target == CharSequence.class || target == Object.class) {
                out[index] = s;
                return true;
            }
            if (!target.isPrimitive() && target.isInstance(s)) {
                out[index] = s;
                return true;
            }
            return false;
        }
        if (arg instanceof RastaJavaObject object) {
            Object raw = object.target();
            if (target == Object.class || (!target.isPrimitive() && target.isInstance(raw))) {
                out[index] = raw;
                return true;
            }
            return false;
        }
        if (arg instanceof RastaJavaClass classHandle) {
            Class<?> raw = classHandle.type();
            if (target == Class.class) {
                out[index] = raw;
                return true;
            }
            if (target == Object.class || (!target.isPrimitive() && target.isInstance(raw))) {
                out[index] = raw;
                return true;
            }
            return false;
        }
        if (arg == RastaValues.UNIT) {
            if (target.isPrimitive()) {
                return false;
            }
            out[index] = null;
            return true;
        }
        return false;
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
