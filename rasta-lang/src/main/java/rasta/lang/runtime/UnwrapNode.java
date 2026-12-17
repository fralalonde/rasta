package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaErr;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

public final class UnwrapNode extends RastaNode {

    @Child
    private RastaNode inner;

    public UnwrapNode(RastaNode inner) {
        this.inner = inner;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object value = inner.execute(frame);
        if (value instanceof RastaErr err) {
            Object payload = err.value();
            String message;
            if (payload instanceof String s) {
                message = s;
            } else if (payload instanceof RastaJavaObject jo && jo.target() instanceof Throwable throwable) {
                message = throwable.toString();
            } else {
                message = RastaValues.display(payload);
            }
            throw new RastaPanic(message);
        }
        return value;
    }
}
