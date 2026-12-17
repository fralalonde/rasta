package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.lang.RastaPanic;
import rasta.lang.RastaStructType;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaValues;

public final class StructLitNode extends RastaNode {

    private final String typeName;
    private final String[] fieldNames;

    @Child
    private RastaNode typeLookup;

    @Children
    private final RastaNode[] values;

    public StructLitNode(String typeName, String[] fieldNames, RastaNode typeLookup, RastaNode[] values) {
        this.typeName = typeName;
        this.fieldNames = fieldNames;
        this.typeLookup = typeLookup;
        this.values = values;
    }

    @Override
    @ExplodeLoop
    public Object execute(VirtualFrame frame) {
        Object typeValue = typeLookup.execute(frame);
        if (!(typeValue instanceof RastaStructType type)) {
            throw new RastaPanic(typeName + " is not a struct");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        for (int i = 0; i < fieldNames.length; i++) {
            String field = fieldNames[i];
            if (!type.hasField(field)) {
                throw new RastaPanic("struct " + type.name() + " has no field " + field);
            }
            fields.put(field, values[i].execute(frame));
        }
        List<String> missing = new ArrayList<>();
        for (String field : type.fields()) {
            if (!fields.containsKey(field)) {
                missing.add(field);
            }
        }
        if (!missing.isEmpty()) {
            throw new RastaPanic("struct " + type.name() + " misses fields: " + String.join(", ", missing));
        }
        return new RastaStructValue(type, fields);
    }
}
