package rasta.lang.nodes;

/** {@code if cond { } else { }} syntax node. Missing else = (). */
public final class IfNode extends ExprNode {

    private final ExprNode cond;
    private final BlockNode thenBranch;
    private final ExprNode elseBranch;

    public IfNode(ExprNode cond, BlockNode thenBranch, ExprNode elseBranch) {
        this.cond = cond;
        this.thenBranch = thenBranch;
        this.elseBranch = elseBranch;
    }

    public ExprNode cond() {
        return cond;
    }

    public BlockNode thenBranch() {
        return thenBranch;
    }

    public ExprNode elseBranch() {
        return elseBranch;
    }
}
