package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** {@code fn name(params) -> Type { body }}. */
public final class FunctionDeclNode extends ExprNode {

    private final String name;
    private final String[] params;
    private final TypeSyntax[] paramTypes;
    private final TypeSyntax returnType;
    private final BlockNode body;

    public FunctionDeclNode(String name, String[] params, BlockNode body) {
        this(name, params, null, null, body);
    }

    public FunctionDeclNode(String name, String[] params, TypeSyntax[] paramTypes,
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

    public BlockNode body() {
        return body;
    }
}
