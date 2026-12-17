package rasta.lang.nodes;

/** {@code expr!} — unwrap the success value from an anonymous union. */
public final class UnwrapNode extends ExprNode {

    private final ExprNode inner;

    public UnwrapNode(ExprNode inner) {
        this.inner = inner;
    }

    public ExprNode inner() {
        return inner;
    }
}
