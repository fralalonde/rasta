package rasta.lang.runtime;

import com.oracle.truffle.api.frame.Frame;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.UnexpectedResultException;

/** Reads a frame slot directly; used by compiled pattern nodes. */
public final class SlotReadNode extends RastaNode {

    private final int depth;
    private final int slot;

    public SlotReadNode(int depth, int slot) {
        this.depth = depth;
        this.slot = slot;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return readSlot(frame, depth, slot);
    }

    @Override
    public long executeLong(VirtualFrame frame) throws UnexpectedResultException {
        if (depth == 0) {
            if (frame.isLong(slot)) {
                return frame.getLong(slot);
            }
        } else {
            Frame target = outerFrame(frame, depth);
            if (target.isLong(slot)) {
                return target.getLong(slot);
            }
        }
        Object value = readSlot(frame, depth, slot);
        if (value instanceof Long l) {
            return l;
        }
        throw new UnexpectedResultException(value);
    }

    @Override
    public double executeDouble(VirtualFrame frame) throws UnexpectedResultException {
        if (depth == 0) {
            if (frame.isDouble(slot)) {
                return frame.getDouble(slot);
            }
        } else {
            Frame target = outerFrame(frame, depth);
            if (target.isDouble(slot)) {
                return target.getDouble(slot);
            }
        }
        Object value = readSlot(frame, depth, slot);
        if (value instanceof Double d) {
            return d;
        }
        throw new UnexpectedResultException(value);
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame) throws UnexpectedResultException {
        if (depth == 0) {
            if (frame.isBoolean(slot)) {
                return frame.getBoolean(slot);
            }
        } else {
            Frame target = outerFrame(frame, depth);
            if (target.isBoolean(slot)) {
                return target.getBoolean(slot);
            }
        }
        Object value = readSlot(frame, depth, slot);
        if (value instanceof Boolean b) {
            return b;
        }
        throw new UnexpectedResultException(value);
    }

    private static Frame outerFrame(VirtualFrame frame, int depth) {
        Object current = frame.getArguments()[0];
        for (int i = 1; i < depth; i++) {
            current = ((Frame) current).getArguments()[0];
        }
        return (Frame) current;
    }
}
