package rasta.lang.nodes;

/** {@code while cond { body }} loop expression; result is (). */
public final class WhileNode extends ExprNode {

    private final ExprNode condition;
    private final BlockNode body;

    public WhileNode(ExprNode condition, BlockNode body) {
        this.condition = condition;
        this.body = body;
    }

    public ExprNode condition() {
        return condition;
    }

    public BlockNode body() {
        return body;
    }
}
