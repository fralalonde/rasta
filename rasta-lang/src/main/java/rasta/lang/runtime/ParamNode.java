package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.UnexpectedResultException;

/** Reads an uncaptured function parameter directly from the call argument array. */
public final class ParamNode extends RastaNode {

    private final String name;
    private final int index;

    public ParamNode(String name, int index) {
        this.name = name;
        this.index = index;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return frame.getArguments()[index + 1];
    }

    @Override
    public long executeLong(VirtualFrame frame) throws UnexpectedResultException {
        Object value = frame.getArguments()[index + 1];
        if (value instanceof Long l) {
            return l;
        }
        throw new UnexpectedResultException(value);
    }

    @Override
    public double executeDouble(VirtualFrame frame) throws UnexpectedResultException {
        Object value = frame.getArguments()[index + 1];
        if (value instanceof Double d) {
            return d;
        }
        throw new UnexpectedResultException(value);
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame) throws UnexpectedResultException {
        Object value = frame.getArguments()[index + 1];
        if (value instanceof Boolean b) {
            return b;
        }
        throw new UnexpectedResultException(value);
    }
}
