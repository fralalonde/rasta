package rasta.lang;

import java.util.List;
import java.util.Objects;

/** Tuple-payload variant value of a declared union with compact 1/2-payload storage. */
public final class RastaUnionTuple implements RastaUnionValue {

    private final RastaUnionType type;
    private final RastaUnionVariant variant;
    private final Object first;
    private final Object second;
    private final Object[] rest;

    public RastaUnionTuple(RastaUnionType type, RastaUnionVariant variant, Object first) {
        this.type = type;
        this.variant = variant;
        this.first = first;
        this.second = null;
        this.rest = null;
        checkPayload(1);
    }

    public RastaUnionTuple(RastaUnionType type, RastaUnionVariant variant, Object first,
            Object second) {
        this.type = type;
        this.variant = variant;
        this.first = first;
        this.second = second;
        this.rest = null;
        checkPayload(2);
    }

    public RastaUnionTuple(RastaUnionType type, RastaUnionVariant variant, Object[] values) {
        this.type = type;
        this.variant = variant;
        checkPayload(values.length);
        this.first = values[0];
        this.second = values.length > 1 ? values[1] : null;
        if (values.length > 2) {
            this.rest = new Object[values.length - 2];
            System.arraycopy(values, 2, rest, 0, rest.length);
        } else {
            this.rest = null;
        }
    }

    private void checkPayload(int size) {
        int arity = variant.arity();
        if (size != arity) {
            if (arity == 0) {
                throw new RastaPanic("union " + type.name() + "." + variant.name()
                        + " is a unit variant");
            }
            throw new RastaPanic("union " + type.name() + "." + variant.name()
                    + " wants " + arity + " payloads, got " + size);
        }
    }

    @Override
    public RastaUnionType type() {
        return type;
    }

    @Override
    public RastaUnionVariant variant() {
        return variant;
    }

    @Override
    public Object payloadAt(int index) {
        if (index == 0) {
            return first;
        }
        if (index == 1) {
            return second;
        }
        return rest[index - 2];
    }

    @Override
    public List<Object> payload() {
        int arity = variant.arity();
        if (arity == 1) {
            return List.of(first);
        }
        if (arity == 2) {
            return List.of(first, second);
        }
        Object[] all = new Object[arity];
        all[0] = first;
        all[1] = second;
        System.arraycopy(rest, 0, all, 2, rest.length);
        return List.of(all);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RastaUnionTuple tuple)) {
            return false;
        }
        if (!type.equals(tuple.type) || !variant.equals(tuple.variant)) {
            return false;
        }
        int arity = variant.arity();
        for (int i = 0; i < arity; i++) {
            if (!Objects.equals(payloadAt(i), tuple.payloadAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = Objects.hash(type, variant);
        int arity = variant.arity();
        for (int i = 0; i < arity; i++) {
            hash = 31 * hash + Objects.hashCode(payloadAt(i));
        }
        return hash;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(type.name()).append('.')
                .append(variant.name()).append('(');
        int arity = variant.arity();
        for (int i = 0; i < arity; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(RastaValues.display(payloadAt(i)));
        }
        return sb.append(')').toString();
    }
}
