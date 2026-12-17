package rasta.lang.nodes;

/** {@code fn(x) { ... }} as an expression. First-class fn. */
public final class LambdaNode extends ExprNode {

    private final String[] params;
    private final BlockNode body;

    public LambdaNode(String[] params, BlockNode body) {
        this.params = params;
        this.body = body;
    }

    public String[] params() {
        return params;
    }

    public BlockNode body() {
        return body;
    }
}
