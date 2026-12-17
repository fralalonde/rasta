package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;

public final class LiteralPattern extends PatternNode {

    private final int inputSlot;

    @Child
    private SlotReadNode subject;

    @Child
    private LiteralTestNode test;

    public LiteralPattern(int inputSlot, LiteralTestNode test) {
        this.inputSlot = inputSlot;
        this.subject = new SlotReadNode(0, inputSlot);
        this.test = test;
    }

    @Override
    public boolean match(VirtualFrame frame, Object value) {
        RastaNode.writeSlot(frame, 0, inputSlot, value);
        return test.executeBoolean(frame);
    }
}
