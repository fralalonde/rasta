package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaBitset;
import rasta.lang.RastaValues;

/** {@code value in bitset} membership test. */
public final class BitsetInNode extends RastaNode {

    @Child
    private RastaNode left;

    @Child
    private RastaNode right;

    public BitsetInNode(RastaNode left, RastaNode right) {
        this.left = left;
        this.right = right;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object value = left.execute(frame);
        Object bits = right.execute(frame);
        if (!(bits instanceof RastaBitset bitset)) {
            throw panic("in: want bitset on right, got " + RastaValues.typeName(bits));
        }
        return bitset.contains(value);
    }
}
