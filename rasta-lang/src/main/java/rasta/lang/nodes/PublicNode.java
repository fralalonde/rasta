package rasta.lang.nodes;

/** {@code pub <declaration>} — expose a top-level item to importers. */
public final class PublicNode extends ExprNode {

    private final ExprNode declaration;

    public PublicNode(ExprNode declaration) {
        this.declaration = declaration;
    }

    public ExprNode declaration() {
        return declaration;
    }
}
