package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** {@code let x[: T] = e;} (fixed) or {@code mut x[: T] = e;} (movable). */
public final class VarDeclNode extends ExprNode {

    private final String name;
    private final boolean mutable;
    private final TypeSyntax typeAnnotation;
    private final ExprNode init;

    public VarDeclNode(String name, boolean mutable, ExprNode init) {
        this(name, mutable, null, init);
    }

    public VarDeclNode(String name, boolean mutable, TypeSyntax typeAnnotation, ExprNode init) {
        this.name = name;
        this.mutable = mutable;
        this.typeAnnotation = typeAnnotation;
        this.init = init;
    }

    public String name() {
        return name;
    }

    public boolean mutable() {
        return mutable;
    }

    public TypeSyntax typeAnnotation() {
        return typeAnnotation;
    }

    public ExprNode init() {
        return init;
    }
}
