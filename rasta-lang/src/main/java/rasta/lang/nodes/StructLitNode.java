package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.lang.Env;
import rasta.lang.RastaPanic;
import rasta.lang.RastaStructType;
import rasta.lang.RastaStructValue;
import rasta.lang.RastaValues;

/** {@code Point { x: 1, y: 2 }}. All fields required. No null, no missing gaps. */
public final class StructLitNode extends ExprNode {

    private final String typeName;
    private final String[] fieldNames;

    @Children
    private ExprNode[] values;

    public StructLitNode(String typeName, String[] fieldNames, ExprNode[] values) {
        this.typeName = typeName;
        this.fieldNames = fieldNames;
        this.values = values;
    }

    @Override
    public Object eval(Env env) {
        Object typeValue = env.lookup(typeName);
        if (!(typeValue instanceof RastaStructType type)) {
            throw new RastaPanic(typeName + " is not a struct");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        for (int i = 0; i < fieldNames.length; i++) {
            String field = fieldNames[i];
            if (!type.hasField(field)) {
                throw new RastaPanic("struct " + type.name() + " has no field " + field);
            }
            fields.put(field, values[i].eval(env));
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
