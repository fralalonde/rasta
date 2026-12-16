package rasta.lang;

/** A first-class enum value. Ordered by ordinal inside its type. */
public record RastaEnumValue(RastaEnumType type, String variant, int ordinal) {

    @Override
    public String toString() {
        return type.name() + "." + variant;
    }
}
