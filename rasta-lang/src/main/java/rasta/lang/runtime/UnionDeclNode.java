package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import java.util.List;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;

public final class UnionDeclNode extends RastaNode {

    private final String name;
    private final List<RastaUnionVariant> variants;
    private final int slot;

    public UnionDeclNode(String name, List<RastaUnionVariant> variants, int slot) {
        this.name = name;
        this.variants = variants;
        this.slot = slot;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        writeSlot(frame, 0, slot, new RastaUnionType(name, variants));
        return RastaValues.UNIT;
    }
}
