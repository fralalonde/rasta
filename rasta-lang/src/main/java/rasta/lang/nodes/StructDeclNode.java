package rasta.lang.nodes;

import rasta.lang.types.TypeSyntax;

/** {@code struct Point { x: Int, y: Int }} syntax. */
public final class StructDeclNode extends ExprNode {

    private final String name;
    private final String[] fieldNames;
    private final String[] fieldTypes;
    private final TypeSyntax[] fieldTypeSyntaxes;
    private final String[] typeParams;

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes) {
        this(name, fieldNames, fieldTypes, null, new String[0]);
    }

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes,
            TypeSyntax[] fieldTypeSyntaxes) {
        this(name, fieldNames, fieldTypes, fieldTypeSyntaxes, new String[0]);
    }

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes,
            TypeSyntax[] fieldTypeSyntaxes, String[] typeParams) {
        this.name = name;
        this.fieldNames = fieldNames;
        this.fieldTypes = fieldTypes;
        this.fieldTypeSyntaxes = fieldTypeSyntaxes;
        this.typeParams = typeParams == null ? new String[0] : typeParams;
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

    public TypeSyntax[] fieldTypeSyntaxes() {
        return fieldTypeSyntaxes;
    }

    public String[] typeParams() {
        return typeParams;
    }
}
