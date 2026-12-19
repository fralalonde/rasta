package rasta.lang;

import com.oracle.truffle.api.TruffleLanguage;
import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.RootNode;
import rasta.lang.runtime.RastaNode;

/** Root of one user function or lambda. Arguments: [capturedFrame, arg0, ...]. */
public final class RastaFunctionRootNode extends RootNode {

    /** Call argument that warms CallTarget initialization without running the body. */
    public static final Object INITIALIZE = new Object();

    private final String name;
    private final int arity;
    private final int[] paramIndices;
    private final int[] paramSlots;
    private final boolean hasReturn;
    private final boolean hasTry;
    private final FrameDescriptor descriptor;

    @Child
    private RastaNode body;

    public RastaFunctionRootNode(RastaLanguage language, String name, FrameDescriptor descriptor,
            int arity, int[] paramIndices, int[] paramSlots, boolean hasReturn, boolean hasTry,
            RastaNode body) {
        super(language, descriptor);
        this.name = name;
        this.arity = arity;
        this.paramIndices = paramIndices;
        this.paramSlots = paramSlots;
        this.hasReturn = hasReturn;
        this.hasTry = hasTry;
        this.descriptor = descriptor;
        this.body = body;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object[] initialArgs = frame.getArguments();
        if (initialArgs != null && initialArgs.length == 1
                && initialArgs[0] == INITIALIZE) {
            return RastaValues.UNIT;
        }
        if (paramSlots.length != 0) {
            Object[] callArgs = frame.getArguments();
            for (int i = 0; i < paramSlots.length; i++) {
                setParam(frame, paramSlots[i], callArgs[paramIndices[i] + 1]);
            }
        }
        if (!hasReturn && !hasTry) {
            return body.execute(frame);
        }
        try {
            return body.execute(frame);
        } catch (ReturnSignal signal) {
            return signal.value;
        } catch (TrySignal signal) {
            return signal.error;
        }
    }

    private static void setParam(VirtualFrame frame, int slot, Object value) {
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
}
