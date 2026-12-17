package rasta.lang;

import java.util.List;

/**
 * A declared tagged union type. Variants carry payloads (tuple variants) or are
 * plain unit tags. Each union also has a companion tag enum named {@code Name.Tag}
 * used by {@code discriminant(value)}.
 */
public record RastaUnionType(String name, List<RastaUnionVariant> variants) {

    public RastaUnionType {
        variants = List.copyOf(variants);
    }

    public RastaUnionVariant findVariant(String variantName) {
        for (int i = 0; i < variants.size(); i++) {
            RastaUnionVariant variant = variants.get(i);
            if (variant.name().equals(variantName)) {
                return variant;
            }
        }
        return null;
    }

    /** Companion tag enum. Variants share names and ordinals with the union. */
    public RastaEnumType tagEnum() {
        List<String> tags = variants.stream().map(RastaUnionVariant::name).toList();
        return new RastaEnumType(name + ".Tag", tags);
    }

    @Override
    public String toString() {
        return "union " + name;
    }
}
