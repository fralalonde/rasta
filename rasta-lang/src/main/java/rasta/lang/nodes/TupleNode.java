package rasta.lang.nodes;

/** {@code (a, b, c)} — tuple value. Access with .0, .1, ... */
public final class TupleNode extends ExprNode {

    private final ExprNode[] items;

    public TupleNode(ExprNode[] items) {
        this.items = items;
    }

    public ExprNode[] items() {
        return items;
    }
}
