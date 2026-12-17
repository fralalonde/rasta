package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaErr;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaJavaRuntime;

public final class QuestionNode extends RastaNode {

    @Child
    private RastaNode inner;

    public QuestionNode(RastaNode inner) {
        this.inner = inner;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        try {
            return inner.execute(frame);
        } catch (RastaJavaRuntime runtime) {
            return new RastaErr(new RastaJavaObject(runtime.throwable()));
        }
    }
}
