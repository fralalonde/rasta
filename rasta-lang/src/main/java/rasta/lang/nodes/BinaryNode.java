package rasta.lang.nodes;

/** Arithmetic, comparison, equality, short-circuit bool ops. Strict types. */
public final class BinaryNode extends ExprNode {

    private final String op;
    private final ExprNode left;
    private final ExprNode right;

    public BinaryNode(String op, ExprNode left, ExprNode right) {
        this.op = op;
        this.left = left;
        this.right = right;
    }

    public String op() {
        return op;
    }

    public ExprNode left() {
        return left;
    }

    public ExprNode right() {
        return right;
    }
}
