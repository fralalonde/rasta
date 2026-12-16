package rasta.lang;

import java.util.List;
import java.util.stream.Collectors;

/** Tuple-payload variant value of a declared union. */
public record RastaUnionTuple(
        RastaUnionType type, RastaUnionVariant variant, List<Object> values) implements RastaUnionValue {

    public RastaUnionTuple {
        values = List.copyOf(values);
        if (variant.isUnit()) {
            throw new RastaPanic("union " + type.name() + "." + variant.name() + " is a unit variant");
        }
        if (values.size() != variant.arity()) {
            throw new RastaPanic("union " + type.name() + "." + variant.name()
                    + " wants " + variant.arity() + " payloads, got " + values.size());
        }
    }

    @Override
    public List<Object> payload() {
        return values;
    }

    @Override
    public String toString() {
        return type.name() + "." + variant.name() + "("
                + values.stream().map(RastaValues::display).collect(Collectors.joining(", ")) + ")";
    }
}
