package rasta.lang.nodes;

/** {@code fn name(params) { body }}. */
public final class FunctionDeclNode extends ExprNode {

    private final String name;
    private final String[] params;
    private final BlockNode body;

    public FunctionDeclNode(String name, String[] params, BlockNode body) {
        this.name = name;
        this.params = params;
        this.body = body;
    }

    public String name() {
        return name;
    }

    public String[] params() {
        return params;
    }

    public BlockNode body() {
        return body;
    }
}
