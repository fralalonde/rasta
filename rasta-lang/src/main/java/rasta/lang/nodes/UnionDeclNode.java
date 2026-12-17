package rasta.lang.nodes;

import java.util.List;
import rasta.lang.RastaUnionVariant;

/** {@code union Shape { Point, Circle(Float) }} syntax. */
public final class UnionDeclNode extends ExprNode {

    private final String name;
    private final List<RastaUnionVariant> variants;

    public UnionDeclNode(String name, List<RastaUnionVariant> variants) {
        this.name = name;
        this.variants = variants;
    }

    public String name() {
        return name;
    }

    public List<RastaUnionVariant> variants() {
        return variants;
    }
}
