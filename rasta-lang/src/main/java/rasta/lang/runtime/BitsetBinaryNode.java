package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaBitset;
import rasta.lang.RastaValues;

/** {@code |}, {@code &}, or {@code -} on bitsets. */
public final class BitsetBinaryNode extends RastaNode {

    private final String op;

    @Child
    private RastaNode left;

    @Child
    private RastaNode right;

    public BitsetBinaryNode(String op, RastaNode left, RastaNode right) {
        this.op = op;
        this.left = left;
        this.right = right;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object l = left.execute(frame);
        Object r = right.execute(frame);
        if (l instanceof RastaBitset lb && r instanceof RastaBitset rb) {
            return switch (op) {
                case "|" -> lb.union(rb);
                case "&" -> lb.intersect(rb);
                case "-" -> lb.difference(rb);
                default -> throw panic("unknown bitset operator: " + op);
            };
        }
        throw panic(op + ": want two bitsets, got " + RastaValues.typeName(l)
                + " and " + RastaValues.typeName(r));
    }
}
