package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;

public final class ArgumentsNode extends RastaNode {

    @Children
    private final RastaNode[] args;

    public ArgumentsNode(RastaNode[] args) {
        this.args = args;
    }

    @Override
    @ExplodeLoop
    public Object execute(VirtualFrame frame) {
        Object[] values = new Object[args.length + 1];
        for (int i = 0; i < args.length; i++) {
            values[i + 1] = args[i].execute(frame);
        }
        return values;
    }
}
