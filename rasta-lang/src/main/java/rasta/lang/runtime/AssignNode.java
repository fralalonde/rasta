package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

public final class AssignNode extends RastaNode {

    private final String name;
    private final int depth;
    private final int slot;
    private final boolean resolved;
    private final boolean mutable;

    @Child
    private RastaNode value;

    public AssignNode(String name, int depth, int slot, boolean resolved, boolean mutable, RastaNode value) {
        this.name = name;
        this.depth = depth;
        this.slot = slot;
        this.resolved = resolved;
        this.mutable = mutable;
        this.value = value;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object evaluated = value.execute(frame);
        if (!resolved) {
            throw new RastaPanic("assign to unbound: " + name);
        }
        if (!mutable) {
            throw new RastaPanic(name + " is immutable (let). Use mut to make it movable.");
        }
        writeSlot(frame, depth, slot, evaluated);
        return RastaValues.UNIT;
    }
}
