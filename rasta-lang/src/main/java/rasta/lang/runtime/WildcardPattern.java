package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;

public final class WildcardPattern extends PatternNode {

    @Override
    public boolean match(VirtualFrame frame, Object value) {
        return true;
    }
}
