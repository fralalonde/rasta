package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaPanic;

public final class BindPattern extends PatternNode {

    private final String name;
    private final int slot;
    private final boolean duplicate;

    public BindPattern(String name, int slot, boolean duplicate) {
        this.name = name;
        this.slot = slot;
        this.duplicate = duplicate;
    }

    @Override
    public boolean match(VirtualFrame frame, Object value) {
        if (duplicate) {
            throw new RastaPanic("duplicate binding in pattern: " + name);
        }
        RastaNode.writeSlot(frame, 0, slot, value);
        return true;
    }
}
