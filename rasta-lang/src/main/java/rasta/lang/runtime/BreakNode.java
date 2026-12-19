package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.BreakSignal;

public final class BreakNode extends RastaNode {

    @Override
    public Object execute(VirtualFrame frame) {
        throw new BreakSignal();
    }
}
