package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaValues;

public final class VarDeclNode extends RastaNode {

    private final int slot;
    private final boolean mutable;
    private final String name;

    @Child
    private RastaNode init;

    public VarDeclNode(String name, int slot, boolean mutable, RastaNode init) {
        this.name = name;
        this.slot = slot;
        this.mutable = mutable;
        this.init = init;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        writeSlot(frame, 0, slot, init.execute(frame));
        return RastaValues.UNIT;
    }

    public String name() {
        return name;
    }

    public boolean mutable() {
        return mutable;
    }
}
