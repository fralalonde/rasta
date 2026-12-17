package rasta.lang.runtime;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.frame.MaterializedFrame;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaFunction;
import rasta.lang.RastaValues;

public final class FunctionDeclNode extends RastaNode {

    private final String name;
    private final int arity;
    private final CallTarget target;
    private final int slot;
    private final boolean capturesParent;
    private final RastaFunction singleton;

    public FunctionDeclNode(String name, int arity, CallTarget target, int slot, boolean capturesParent) {
        this.name = name;
        this.arity = arity;
        this.target = target;
        this.slot = slot;
        this.capturesParent = capturesParent;
        this.singleton = capturesParent ? null : new RastaFunction(name, arity, target, null);
    }

    @Override
    public Object execute(VirtualFrame frame) {
        RastaFunction function = capturesParent
                ? new RastaFunction(name, arity, target, frame.materialize())
                : singleton;
        writeSlot(frame, 0, slot, function);
        return RastaValues.UNIT;
    }
}
