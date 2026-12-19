package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaRef;

public final class RefNode extends RastaNode {

    @Child
    private RastaNode inner;

    public RefNode(RastaNode inner) {
        this.inner = inner;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return new RastaRef(inner.execute(frame));
    }
}
