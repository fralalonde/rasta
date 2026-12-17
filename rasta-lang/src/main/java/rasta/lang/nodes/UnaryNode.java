package rasta.lang.nodes;

public final class UnaryNode extends ExprNode {

    private final String op;
    private final ExprNode operand;

    public UnaryNode(String op, ExprNode operand) {
        this.op = op;
        this.operand = operand;
    }

    public String op() {
        return op;
    }

    public ExprNode operand() {
        return operand;
    }
}
