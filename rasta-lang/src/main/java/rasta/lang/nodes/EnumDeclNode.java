package rasta.lang.nodes;

/** {@code enum Name { A, B, C }} syntax. */
public final class EnumDeclNode extends ExprNode {

    private final String name;
    private final String[] variants;
    private final String[] typeParams;

    public EnumDeclNode(String name, String[] variants) {
        this(name, variants, new String[0]);
    }

    public EnumDeclNode(String name, String[] variants, String[] typeParams) {
        this.name = name;
        this.variants = variants;
        this.typeParams = typeParams == null ? new String[0] : typeParams;
    }

    public String name() {
        return name;
    }

    public String[] variants() {
        return variants;
    }

    public String[] typeParams() {
        return typeParams;
    }
}
