package rasta.lang.nodes;

import java.util.List;
import rasta.lang.RastaUnionVariant;
import rasta.lang.types.TypeSyntax;

/** {@code union Shape { Point, Circle(Float) }} syntax. */
public final class UnionDeclNode extends ExprNode {

    private final String name;
    private final List<RastaUnionVariant> variants;
    private final List<List<TypeSyntax>> variantPayloadTypes;
    private final String[] typeParams;

    public UnionDeclNode(String name, List<RastaUnionVariant> variants) {
        this(name, variants, null, new String[0]);
    }

    public UnionDeclNode(String name, List<RastaUnionVariant> variants,
            List<List<TypeSyntax>> variantPayloadTypes) {
        this(name, variants, variantPayloadTypes, new String[0]);
    }

    public UnionDeclNode(String name, List<RastaUnionVariant> variants,
            List<List<TypeSyntax>> variantPayloadTypes, String[] typeParams) {
        this.name = name;
        this.variants = variants;
        this.variantPayloadTypes = variantPayloadTypes;
        this.typeParams = typeParams == null ? new String[0] : typeParams;
    }

    public String name() {
        return name;
    }

    public List<RastaUnionVariant> variants() {
        return variants;
    }

    public List<List<TypeSyntax>> variantPayloadTypes() {
        return variantPayloadTypes;
    }

    public String[] typeParams() {
        return typeParams;
    }
}
