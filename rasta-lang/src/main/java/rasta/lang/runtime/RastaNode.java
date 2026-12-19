package rasta.lang.runtime;

import com.oracle.truffle.api.frame.Frame;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.nodes.UnexpectedResultException;
import rasta.lang.RastaPanic;
import rasta.lang.RastaSourceLocation;
import rasta.lang.RastaValues;

/** Base of compiled Rasta nodes. Primitive helpers keep hot paths unboxed. */
public abstract class RastaNode extends Node {

    private RastaSourceLocation sourceLocation;

    public abstract Object execute(VirtualFrame frame);

    public final RastaNode locatedAt(RastaSourceLocation location) {
        this.sourceLocation = location;
        return this;
    }

    public final RastaSourceLocation sourceLocation() {
        return sourceLocation;
    }

    protected final RastaPanic panic(String message) {
        return new RastaPanic(message, sourceLocation);
    }

    public long executeLong(VirtualFrame frame) throws UnexpectedResultException {
        Object value = execute(frame);
        if (value instanceof Long l) {
            return l;
        }
        throw new UnexpectedResultException(value);
    }

    public double executeDouble(VirtualFrame frame) throws UnexpectedResultException {
        Object value = execute(frame);
        if (value instanceof Double d) {
            return d;
        }
        throw new UnexpectedResultException(value);
    }

    public boolean executeBoolean(VirtualFrame frame) throws UnexpectedResultException {
        Object value = execute(frame);
        if (value instanceof Boolean b) {
            return b;
        }
        throw new UnexpectedResultException(value);
    }

    private static Frame parentFrame(VirtualFrame frame, int depth) {
        Object[] args = frame.getArguments();
        Object current = args[0];
        for (int i = 1; i < depth; i++) {
            current = ((Frame) current).getArguments()[0];
        }
        return (Frame) current;
    }

    public static Object readSlot(VirtualFrame frame, int depth, int slot) {
        if (depth == 0) {
            return frame.getValue(slot);
        }
        return parentFrame(frame, depth).getValue(slot);
    }

    public static void writeSlot(VirtualFrame frame, int depth, int slot, Object value) {
        if (depth == 0) {
            writeSlot(frame, slot, value);
        } else {
            writeSlot(parentFrame(frame, depth), slot, value);
        }
    }

    public static void writeSlot(VirtualFrame frame, int slot, Object value) {
        if (value instanceof Long l) {
            frame.setLong(slot, l);
        } else if (value instanceof Double d) {
            frame.setDouble(slot, d);
        } else if (value instanceof Boolean b) {
            frame.setBoolean(slot, b);
        } else {
            frame.setObject(slot, value);
        }
    }

    public static void writeSlot(Frame frame, int slot, Object value) {
        if (value instanceof Long l) {
            frame.setLong(slot, l);
        } else if (value instanceof Double d) {
            frame.setDouble(slot, d);
        } else if (value instanceof Boolean b) {
            frame.setBoolean(slot, b);
        } else {
            frame.setObject(slot, value);
        }
    }

    protected static Object readSlotOrUnbound(VirtualFrame frame, int depth, int slot) {
        return readSlot(frame, depth, slot);
    }

    protected static boolean isUnbound(Object value) {
        return value == RastaValues.UNBOUND;
    }
}
