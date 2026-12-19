package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import rasta.lang.RastaBitset;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaPanic;

/** Evaluates a bitset literal into a compact word mask. */
public final class BitsetLitNode extends RastaNode {

    private final RastaBitset.Domain domain;

    @Children
    private final RastaNode[] elements;

    public BitsetLitNode(RastaBitset.Domain domain, RastaNode[] elements) {
        this.domain = domain;
        this.elements = elements;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        long[] words = new long[RastaBitset.wordCount(domain.width())];
        for (RastaNode element : elements) {
            Object value = element.execute(frame);
            int index;
            if (domain.enumDomain()) {
                if (!(value instanceof RastaEnumValue enumValue)) {
                    throw panic("bitset of " + domain.enumName()
                            + " wants enum values, got " + rasta.lang.RastaValues.typeName(value));
                }
                if (!enumValue.type().name().equals(domain.enumName())) {
                    throw panic("bitset of " + domain.enumName() + " got "
                            + enumValue.type().name() + "." + enumValue.variant());
                }
                index = enumValue.ordinal();
            } else {
                if (!(value instanceof Long number)) {
                    throw panic("bitset of " + domain.displayName()
                            + " wants Int, got " + rasta.lang.RastaValues.typeName(value));
                }
                long offset = number - domain.min();
                if (offset < 0 || offset >= domain.width()) {
                    throw new RastaPanic("bitset element out of range: " + number
                            + " (want " + domain.min() + ".." + domain.max() + ")",
                            sourceLocation());
                }
                index = (int) offset;
            }
            if (index < 0 || index >= domain.width()) {
                throw panic("bitset element ordinal out of range: " + index);
            }
            words[index >>> 6] |= 1L << (index & 63);
        }
        return new RastaBitset(domain, words);
    }
}
