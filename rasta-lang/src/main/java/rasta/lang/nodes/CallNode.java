package rasta.lang.nodes;

public final class CallNode extends ExprNode {

    private final ExprNode callee;
    private final ExprNode[] args;

    public CallNode(ExprNode callee, ExprNode[] args) {
        this.callee = callee;
        this.args = args;
    }

    public ExprNode callee() {
        return callee;
    }

    public ExprNode[] args() {
        return args;
    }
}
