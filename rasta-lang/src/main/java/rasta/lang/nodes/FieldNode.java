package rasta.lang.nodes;

/** Member access and uniform method call syntax. */
public final class FieldNode extends ExprNode {

    private final ExprNode base;
    private final String field;

    public FieldNode(ExprNode base, String field) {
        this.base = base;
        this.field = field;
    }

    public ExprNode base() {
        return base;
    }

    public String field() {
        return field;
    }
}
