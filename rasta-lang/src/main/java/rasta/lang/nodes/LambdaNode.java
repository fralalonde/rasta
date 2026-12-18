package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** {@code fn(x) -> T { ... }} as an expression. First-class fn. */
public final class LambdaNode extends ExprNode {

    private final String[] params;
    private final TypeSyntax[] paramTypes;
    private final TypeSyntax returnType;
    private final BlockNode body;

    public LambdaNode(String[] params, BlockNode body) {
        this(params, null, null, body);
    }

    public LambdaNode(String[] params, TypeSyntax[] paramTypes, TypeSyntax returnType,
            BlockNode body) {
        this.params = params;
        this.paramTypes = paramTypes;
        this.returnType = returnType;
        this.body = body;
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
