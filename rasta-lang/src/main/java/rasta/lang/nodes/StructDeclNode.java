package rasta.lang.nodes;

import java.util.Arrays;
import rasta.lang.Env;
import rasta.lang.RastaStructType;
import rasta.lang.RastaValues;

/**
 * {@code struct Point { x: Int, y: Int }}. Declares a nominal closed struct type.
 * Field types are parsed and kept for the checker/editor; bootstrap eval stores names.
 */
public final class StructDeclNode extends ExprNode {

    private final String name;
    private final String[] fieldNames;
    private final String[] fieldTypes;

    public StructDeclNode(String name, String[] fieldNames, String[] fieldTypes) {
        this.name = name;
        this.fieldNames = fieldNames;
        this.fieldTypes = fieldTypes;
    }

    @Override
    public Object eval(Env env) {
        env.declare(name, new RastaStructType(name,
                Arrays.asList(fieldNames), Arrays.asList(fieldTypes)), false);
        return RastaValues.UNIT;
    }
}
