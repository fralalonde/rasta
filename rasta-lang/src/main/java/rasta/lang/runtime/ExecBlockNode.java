package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import com.oracle.truffle.api.nodes.NodeInfo;
import rasta.lang.RastaValues;

@NodeInfo(shortName = "block")
public final class ExecBlockNode extends RastaNode {

    @Children
    private final RastaNode[] statements;

    public ExecBlockNode(RastaNode[] statements) {
        this.statements = statements;
    }

    @Override
    @ExplodeLoop
    public Object execute(VirtualFrame frame) {
        Object last = RastaValues.UNIT;
        for (RastaNode statement : statements) {
            last = statement.execute(frame);
        }
        return last;
    }
}
