package rasta.lang.nodes;

/** {@code try expr} — propagate an Err alternative by returning it from the enclosing fn. */
public final class TryNode extends ExprNode {

    private final ExprNode inner;

    public TryNode(ExprNode inner) {
        this.inner = inner;
    }

    public ExprNode inner() {
        return inner;
    }
}
