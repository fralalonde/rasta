package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaErr;
import rasta.lang.TrySignal;

public final class TryNode extends RastaNode {

    @Child
    private RastaNode inner;

    public TryNode(RastaNode inner) {
        this.inner = inner;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object value = inner.execute(frame);
        if (value instanceof RastaErr err) {
            throw new TrySignal(err);
        }
        return value;
    }
}
