package rasta.lang.nodes;

import java.util.List;
import rasta.lang.Env;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;

/**
 * {@code union Shape { Point, Circle(Float), Rect(Float, Float) }}.
 * Declares a nominal tagged union. Variants are accessed through the union name:
 * {@code Shape.Point} (unit value) or {@code Shape.Circle(1.5)} (constructor).
 * The companion tag enum is {@code Shape.Tag}; {@code discriminant(value)} returns it.
 */
public final class UnionDeclNode extends ExprNode {

    private final String name;
    private final List<RastaUnionVariant> variants;

    public UnionDeclNode(String name, List<RastaUnionVariant> variants) {
        this.name = name;
        this.variants = variants;
    }

    @Override
    public Object eval(Env env) {
        env.declare(name, new RastaUnionType(name, variants), false);
        return RastaValues.UNIT;
    }
}
