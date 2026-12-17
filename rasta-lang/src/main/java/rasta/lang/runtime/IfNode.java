package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaValues;

public final class IfNode extends RastaNode {

    @Child
    private TruthyNode condition;

    @Child
    private RastaNode thenBranch;

    @Child
    private RastaNode elseBranch;

    public IfNode(TruthyNode condition, RastaNode thenBranch, RastaNode elseBranch) {
        this.condition = condition;
        this.thenBranch = thenBranch;
        this.elseBranch = elseBranch;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        if (condition.executeBoolean(frame)) {
            return thenBranch.execute(frame);
        }
        return elseBranch == null ? RastaValues.UNIT : elseBranch.execute(frame);
    }
}
