package rasta.lang;

import java.util.List;

/** One closed enum type. Variants are ordered. No inheritance. */
public record RastaEnumType(String name, List<String> variants) {

    public RastaEnumType {
        variants = List.copyOf(variants);
    }

    public int indexOf(String variant) {
        return variants.indexOf(variant);
    }

    public RastaEnumValue variant(int ordinal) {
        return new RastaEnumValue(this, variants.get(ordinal), ordinal);
    }

    public RastaEnumValue variant(String variant) {
        int i = indexOf(variant);
        if (i < 0) {
            throw new RastaPanic("enum " + name + " has no variant " + variant);
        }
        return variant(i);
    }

    @Override
    public String toString() {
        return "enum " + name;
    }
}
