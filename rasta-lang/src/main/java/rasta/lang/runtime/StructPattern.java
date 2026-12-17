package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import rasta.lang.RastaPanic;
import rasta.lang.RastaStructValue;

public final class StructPattern extends PatternNode {

    public record FieldPattern(String name, PatternNode pattern) {
    }

    private final String typeName;

    @Children
    private final PatternNode[] patterns;

    private final String[] fieldNames;

    public StructPattern(String typeName, String[] fieldNames, PatternNode[] patterns) {
        this.typeName = typeName;
        this.fieldNames = fieldNames;
        this.patterns = patterns;
    }

    @Override
    @ExplodeLoop
    public boolean match(VirtualFrame frame, Object value) {
        if (!(value instanceof RastaStructValue struct) || !struct.type().name().equals(typeName)) {
            return false;
        }
        for (int i = 0; i < fieldNames.length; i++) {
            String field = fieldNames[i];
            if (!struct.hasField(field)) {
                throw new RastaPanic("struct " + typeName + " has no field " + field);
            }
            if (!patterns[i].match(frame, struct.get(field))) {
                return false;
            }
        }
        return true;
    }
}
