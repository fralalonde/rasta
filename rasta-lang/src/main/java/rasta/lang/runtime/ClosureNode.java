package rasta.lang.runtime;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.frame.MaterializedFrame;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaFunction;

public final class ClosureNode extends RastaNode {

    private final String name;
    private final int arity;
    private final CallTarget target;
    private final boolean capturesParent;
    private final RastaFunction singleton;

    public ClosureNode(String name, int arity, CallTarget target, boolean capturesParent) {
        this.name = name;
        this.arity = arity;
        this.target = target;
        this.capturesParent = capturesParent;
        this.singleton = capturesParent ? null : new RastaFunction(name, arity, target, null);
    }

    @Override
    public Object execute(VirtualFrame frame) {
        if (!capturesParent) {
            return singleton;
        }
        MaterializedFrame captured = frame.materialize();
        return new RastaFunction(name, arity, target, captured);
    }
}
