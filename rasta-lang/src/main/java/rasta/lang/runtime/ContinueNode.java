package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.ContinueSignal;

public final class ContinueNode extends RastaNode {

    @Override
    public Object execute(VirtualFrame frame) {
        throw new ContinueSignal();
    }
}
