package rasta.lang.types;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Static types for the Rasta checker. Type variables use union-find binding. */
public abstract sealed class Type
        permits Type.Named, Type.Param, Type.Meta, Type.UnitType, Type.NeverType,
                Type.DynamicType, Type.Var, Type.TupleType, Type.FnType, Type.ErrType,
                Type.UnionType, Type.RefType, Type.BuiltinType, Type.BoundBuiltinType,
                Type.BitsetType, Type.JavaCallableType {

    public enum Kind {
        INT, FLOAT, BOOL, TEXT,
        ENUM, STRUCT, UNION, INTERFACE,
        FUNCTION, ATOMIC, CHANNEL, REFLECTION, JAVA_CLASS, JAVA_OBJECT, FOREIGN_FN, EXCEPTION,
        HOST
    }

    public static final class Named extends Type {
        public final String name;
        public final Kind kind;
        public final List<Type> args;

        public Named(String name, Kind kind) {
            this(name, kind, List.of());
        }

        public Named(String name, Kind kind, List<Type> args) {
            this.name = name;
            this.kind = kind;
            this.args = List.copyOf(args);
        }
    }

    /** A rigid type parameter in a generic declaration template, e.g. T in Option<T>. */
    public static final class Param extends Type {
        public final String name;

        public Param(String name) {
            this.name = name;
        }
    }

    public static final class Meta extends Type {
        public final Named target;
        public final Kind kind;

        public Meta(Named target, Kind kind) {
            this.target = target;
            this.kind = kind;
        }
    }

    public static final class UnitType extends Type {
    }

    public static final class NeverType extends Type {
    }

    public static final class DynamicType extends Type {
    }

    public static final class Var extends Type {
        public final int id;
        public Type instance;
        public final Set<String> constraints = new LinkedHashSet<>();
        /** Explicit generic function parameter while checking its body. */
        public boolean rigid;
        /** Display label for rigid generic parameters, e.g. T. */
        public String label;

        public Var(int id) {
            this.id = id;
        }

        public boolean hasConstraint(String constraint) {
            return constraints.contains(constraint);
        }
    }

    public static final class TupleType extends Type {
        public final List<Type> items;

        public TupleType(List<Type> items) {
            this.items = List.copyOf(items);
        }
    }

    public static final class FnType extends Type {
        public final List<Type> params;
        public final Type result;

        public FnType(List<Type> params, Type result) {
            this.params = List.copyOf(params);
            this.result = result;
        }
    }

    public static final class ErrType extends Type {
        /** Null means any Err payload (wildcard). */
        public final Type payload;

        public ErrType(Type payload) {
            this.payload = payload;
        }
    }

    public static final class UnionType extends Type {
        public final List<Type> members;

        public UnionType(List<Type> members) {
            this.members = List.copyOf(members);
        }
    }

    public static final class RefType extends Type {
        public final Type inner;

        public RefType(Type inner) {
            this.inner = inner;
        }
    }

    /** Fixed-domain bitset over an enum's ordinals or an integer range. */
    public static final class BitsetType extends Type {
        public final Named enumType;
        public final long min;
        public final long max;
        public final int width;

        public BitsetType(Named enumType, long min, long max, int width) {
            this.enumType = enumType;
            this.min = min;
            this.max = max;
            this.width = width;
        }
    }

    public static final class BuiltinType extends Type {
        public final String name;

        public BuiltinType(String name) {
            this.name = name;
        }
    }

    public static final class BoundBuiltinType extends Type {
        public final String name;
        public final Type receiver;

        public BoundBuiltinType(String name, Type receiver) {
            this.name = name;
            this.receiver = receiver;
        }
    }

    /** Reflected Java constructor or overload group discovered by static FFI typing. */
    public static final class JavaCallableType extends Type {
        public final Class<?> owner;
        public final String name;
        public final List<Method> methods;
        public final List<Constructor<?>> constructors;
        public final boolean staticContext;
        public final boolean constructor;

        public JavaCallableType(Class<?> owner, String name, List<Method> methods,
                List<Constructor<?>> constructors, boolean staticContext, boolean constructor) {
            this.owner = owner;
            this.name = name;
            this.methods = List.copyOf(methods);
            this.constructors = List.copyOf(constructors);
            this.staticContext = staticContext;
            this.constructor = constructor;
        }
    }

    public static final Named INT = new Named("Int", Kind.INT);
    public static final Named FLOAT = new Named("Float", Kind.FLOAT);
    public static final Named BOOL = new Named("Bool", Kind.BOOL);
    public static final Named TEXT = new Named("Text", Kind.TEXT);
    public static final Named FN = new Named("Fn", Kind.FUNCTION);
    public static final Named ATOMIC = new Named("Atomic", Kind.ATOMIC);
    public static final Named CHANNEL = new Named("Channel", Kind.CHANNEL);
    public static final Named REFLECTION = new Named("Reflection", Kind.REFLECTION);
    public static final Named JAVA_CLASS = new Named("JavaClass", Kind.JAVA_CLASS);
    public static final Named JAVA_OBJECT = new Named("JavaObject", Kind.JAVA_OBJECT);
    public static final Named FOREIGN_FN = new Named("ForeignFn", Kind.FOREIGN_FN);
    public static final Named BYTES = new Named("Bytes", Kind.HOST);
    public static final Named BYTES_BUILDER = new Named("BytesBuilder", Kind.HOST);
    public static final Named PATH = new Named("Path", Kind.HOST);
    public static final Named READER = new Named("Reader", Kind.HOST);
    public static final Named WRITER = new Named("Writer", Kind.HOST);
    public static final Named COMMAND = new Named("Command", Kind.HOST);
    public static final Named PROCESS = new Named("Process", Kind.HOST);
    public static final Named PROCESS_OUTPUT = new Named("ProcessOutput", Kind.HOST);
    public static final Named PATH_ITER = new Named("PathIter", Kind.HOST);
    public static final Named ZIP_WRITER = new Named("ZipWriter", Kind.HOST);
    public static final Named ZIP_READER = new Named("ZipReader", Kind.HOST);
    public static final UnitType UNIT = new UnitType();
    public static final NeverType NEVER = new NeverType();
    public static final DynamicType DYNAMIC = new DynamicType();
    public static final ErrType ERR_ANY = new ErrType(null);

    public static final String NUMERIC = "numeric";
    public static final String ENUM = "enum";
    public static final String UNION = "union";

    public static boolean isNumericNamed(Type t) {
        if (!(t instanceof Named n)) {
            return false;
        }
        return n.kind == Kind.INT || n.kind == Kind.FLOAT;
    }

    public static boolean isErr(Type t) {
        return t instanceof ErrType;
    }

    /** Scheme over a type with quantified variables. */
    public static final class Scheme {
        public final List<Var> vars;
        public final Type type;

        public Scheme(List<Var> vars, Type type) {
            this.vars = List.copyOf(vars);
            this.type = type;
        }

        public static Scheme mono(Type type) {
            return new Scheme(List.of(), type);
        }
    }
}
