package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;

public final class NotEqualsNode extends RastaNode {

    @Child
    private EqualsNode equals;

    public NotEqualsNode(EqualsNode equals) {
        this.equals = equals;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return executeBoolean(frame);
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame) {
        return !equals.executeBoolean(frame);
    }
}
