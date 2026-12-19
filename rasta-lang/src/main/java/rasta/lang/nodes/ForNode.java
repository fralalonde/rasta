package rasta.lang.nodes;

/** {@code for name in iterable { body }} loop statement; result is (). */
public final class ForNode extends ExprNode {

    private final String name;
    private final ExprNode iterable;
    private final BlockNode body;

    public ForNode(String name, ExprNode iterable, BlockNode body) {
        this.name = name;
        this.iterable = iterable;
        this.body = body;
    }

    public String name() {
        return name;
    }

    public ExprNode iterable() {
        return iterable;
    }

    public BlockNode body() {
        return body;
    }
}
