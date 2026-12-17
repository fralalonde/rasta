package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;

public final class LogicalOrNode extends RastaNode {

    @Child
    private TruthyNode left;

    @Child
    private TruthyNode right;

    public LogicalOrNode(TruthyNode left, TruthyNode right) {
        this.left = left;
        this.right = right;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return executeBoolean(frame);
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame) {
        if (left.executeBoolean(frame)) {
            return true;
        }
        return right.executeBoolean(frame);
    }
}
