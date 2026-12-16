package rasta.lang;

import java.util.List;

/** One variant of a declared union. Unit variants carry no payload. */
public record RastaUnionVariant(String name, int ordinal, List<String> payloadTypes) {

    public RastaUnionVariant {
        payloadTypes = List.copyOf(payloadTypes);
    }

    public int arity() {
        return payloadTypes.size();
    }

    public boolean isUnit() {
        return payloadTypes.isEmpty();
    }
}
