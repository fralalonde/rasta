package rasta.lang;

import java.util.List;

/**
 * Runtime value of a declared union. Java sealed interface + permitted records:
 * the bootstrap mirror of lowering each declared union to its own sealed interface
 * with one record per variant.
 */
public sealed interface RastaUnionValue permits RastaUnionUnit, RastaUnionTuple {

    RastaUnionType type();

    RastaUnionVariant variant();

    List<Object> payload();

    default Object payloadAt(int index) {
        return payload().get(index);
    }
}
