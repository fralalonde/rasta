package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.RastaTuple;

public final class TupleNode extends RastaNode {

    @Children
    private final RastaNode[] items;

    public TupleNode(RastaNode[] items) {
        this.items = items;
    }

    @Override
    @ExplodeLoop
    public Object execute(VirtualFrame frame) {
        List<Object> values = new ArrayList<>(items.length);
        for (RastaNode item : items) {
            values.add(item.execute(frame));
        }
        return new RastaTuple(values);
    }
}
