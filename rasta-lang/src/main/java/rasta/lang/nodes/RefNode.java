package rasta.lang.nodes;

/** {@code ref expr} — construct an explicit mutable reference cell. */
public final class RefNode extends ExprNode {

    private final ExprNode inner;

    public RefNode(ExprNode inner) {
        this.inner = inner;
    }

    public ExprNode inner() {
        return inner;
    }
}
