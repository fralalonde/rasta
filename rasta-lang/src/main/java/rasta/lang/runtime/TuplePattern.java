package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import rasta.lang.RastaTuple;

public final class TuplePattern extends PatternNode {

    @Children
    private final PatternNode[] items;

    public TuplePattern(PatternNode[] items) {
        this.items = items;
    }

    @Override
    @ExplodeLoop
    public boolean match(VirtualFrame frame, Object value) {
        if (!(value instanceof RastaTuple tuple) || tuple.items().size() != items.length) {
            return false;
        }
        for (int i = 0; i < items.length; i++) {
            if (!items[i].match(frame, tuple.items().get(i))) {
                return false;
            }
        }
        return true;
    }
}
