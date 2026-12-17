package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import java.util.Arrays;
import rasta.lang.RastaStructType;
import rasta.lang.RastaValues;

public final class StructDeclNode extends RastaNode {

    private final String name;
    private final String[] fieldNames;
    private final String[] fieldTypes;
    private final int slot;

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes, int slot) {
        this.name = name;
        this.fieldNames = fieldNames;
        this.fieldTypes = fieldTypes;
        this.slot = slot;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        writeSlot(frame, 0, slot, new RastaStructType(name,
                Arrays.asList(fieldNames), Arrays.asList(fieldTypes)));
        return RastaValues.UNIT;
    }
}
