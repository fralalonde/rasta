package rasta.lang.nodes;

/** {@code Point { x: 1, y: 2 }}. All fields required. */
public final class StructLitNode extends ExprNode {

    private final String typeName;
    private final String[] fieldNames;
    private final ExprNode[] values;

    public StructLitNode(String typeName, String[] fieldNames, ExprNode[] values) {
        this.typeName = typeName;
        this.fieldNames = fieldNames;
        this.values = values;
    }

    public String typeName() {
        return typeName;
    }

    public String[] fieldNames() {
        return fieldNames;
    }

    public ExprNode[] values() {
        return values;
    }
}
