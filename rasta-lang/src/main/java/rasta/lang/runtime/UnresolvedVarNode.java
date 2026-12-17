package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaPanic;

public final class UnresolvedVarNode extends RastaNode {

    private final String name;

    public UnresolvedVarNode(String name) {
        this.name = name;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        throw new RastaPanic("unbound: " + name);
    }
}
