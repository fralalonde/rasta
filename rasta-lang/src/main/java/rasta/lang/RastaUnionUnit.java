package rasta.lang;

import java.util.List;

/** Payload-free variant value of a declared union. */
public record RastaUnionUnit(RastaUnionType type, RastaUnionVariant variant) implements RastaUnionValue {

    public RastaUnionUnit {
        if (!variant.isUnit()) {
            throw new RastaPanic("union " + type.name() + "." + variant.name()
                    + " wants " + variant.arity() + " payloads");
        }
    }

    @Override
    public List<Object> payload() {
        return List.of();
    }

    @Override
    public String toString() {
        return type.name() + "." + variant.name();
    }
}
