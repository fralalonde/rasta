package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaValues;

public final class EnumDeclNode extends RastaNode {

    private final String name;
    private final String[] variants;
    private final int typeSlot;
    private final int[] variantSlots;

    public EnumDeclNode(String name, String[] variants, int typeSlot, int[] variantSlots) {
        this.name = name;
        this.variants = variants;
        this.typeSlot = typeSlot;
        this.variantSlots = variantSlots;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        RastaEnumType type = new RastaEnumType(name, java.util.Arrays.asList(variants));
        writeSlot(frame, 0, typeSlot, type);
        for (int i = 0; i < variants.length; i++) {
            writeSlot(frame, 0, variantSlots[i], type.variant(i));
        }
        return RastaValues.UNIT;
    }
}
