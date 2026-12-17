package rasta.lang.nodes;

/** {@code enum Name { A, B, C }} syntax. */
public final class EnumDeclNode extends ExprNode {

    private final String name;
    private final String[] variants;

    public EnumDeclNode(String name, String[] variants) {
        this.name = name;
        this.variants = variants;
    }

    public String name() {
        return name;
    }

    public String[] variants() {
        return variants;
    }
}
