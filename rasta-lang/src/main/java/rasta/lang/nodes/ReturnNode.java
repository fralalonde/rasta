package rasta.lang.nodes;

public final class ReturnNode extends ExprNode {

    private final ExprNode value;

    public ReturnNode(ExprNode value) {
        this.value = value;
    }

    public ExprNode value() {
        return value;
    }
}
