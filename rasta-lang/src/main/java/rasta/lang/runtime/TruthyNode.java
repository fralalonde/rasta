package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.NodeField;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/** DSL specialization for boolean control-flow conditions. */
@NodeChild("condition")
@NodeField(name = "context", type = String.class)
public abstract class TruthyNode extends RastaNode {

    protected abstract String getContext();

    @Specialization
    protected boolean truth(boolean value) {
        return value;
    }

    @Specialization
    protected boolean truth(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        throw new RastaPanic(getContext() + ": want Bool, got " + RastaValues.typeName(value));
    }

    @Override
    public abstract boolean executeBoolean(VirtualFrame frame);
}
