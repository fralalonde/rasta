package rasta.lang.nodes;

/** {@code struct Point { x: Int, y: Int }} syntax. */
public final class StructDeclNode extends ExprNode {

    private final String name;
    private final String[] fieldNames;
    private final String[] fieldTypes;

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes) {
        this.name = name;
        this.fieldNames = fieldNames;
        this.fieldTypes = fieldTypes;
    }

    public String name() {
        return name;
    }

    public String[] fieldNames() {
        return fieldNames;
    }

    public String[] fieldTypes() {
        return fieldTypes;
    }
}
