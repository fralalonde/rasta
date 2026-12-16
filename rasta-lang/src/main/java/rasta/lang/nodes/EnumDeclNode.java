package rasta.lang.nodes;

import rasta.lang.Env;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaValues;

/**
 * {@code enum Name { A, B, C }}. Declares the enum type name and each variant as a
 * fixed binding in the current scope. Variants are ordinary first-class values;
 * {@code Name.B} also works.
 */
public final class EnumDeclNode extends ExprNode {

    private final String name;
    private final String[] variants;

    public EnumDeclNode(String name, String[] variants) {
        this.name = name;
        this.variants = variants;
    }

    @Override
    public Object eval(Env env) {
        RastaEnumType type = new RastaEnumType(name, java.util.Arrays.asList(variants));
        env.declare(name, type, false);
        for (int i = 0; i < variants.length; i++) {
            env.declare(variants[i], type.variant(i), false);
        }
        return RastaValues.NADA;
    }
}
