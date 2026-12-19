package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** Method declaration inside {@code trait} or {@code give}; body is null for required methods. */
public final class MethodDeclNode extends ExprNode {

    private final String name;
    private final String[] params;
    private final TypeSyntax[] paramTypes;
    private final TypeSyntax returnType;
    private final BlockNode body;

    public MethodDeclNode(String name, String[] params, TypeSyntax[] paramTypes,
            TypeSyntax returnType, BlockNode body) {
        this.name = name;
        this.params = params;
        this.paramTypes = paramTypes;
        this.returnType = returnType;
        this.body = body;
    }

    public String name() {
        return name;
    }

    public String[] params() {
        return params;
    }

    public TypeSyntax[] paramTypes() {
        return paramTypes;
    }

    public TypeSyntax returnType() {
        return returnType;
    }

    /** Null for a required trait method signature. */
    public BlockNode body() {
        return body;
    }
}
