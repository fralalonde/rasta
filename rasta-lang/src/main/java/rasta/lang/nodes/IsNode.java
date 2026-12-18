package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** {@code expr is Type} — runtime tag test and static narrowing guard. */
public final class IsNode extends ExprNode {

    private final ExprNode expr;
    private final TypeSyntax type;

    public IsNode(ExprNode expr, TypeSyntax type) {
        this.expr = expr;
        this.type = type;
    }

    public ExprNode expr() {
        return expr;
    }

    public TypeSyntax type() {
        return type;
    }
}
