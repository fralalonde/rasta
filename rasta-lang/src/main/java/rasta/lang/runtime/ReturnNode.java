package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.ReturnSignal;

public final class ReturnNode extends RastaNode {

    @Child
    private RastaNode value;

    public ReturnNode(RastaNode value) {
        this.value = value;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        throw new ReturnSignal(value.execute(frame));
    }
}
