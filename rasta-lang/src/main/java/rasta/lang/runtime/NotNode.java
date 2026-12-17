package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

@NodeChild("operand")
public abstract class NotNode extends RastaNode {

    @Specialization
    protected boolean not(boolean value) {
        return !value;
    }

    @Specialization
    protected boolean not(Object value) {
        if (value instanceof Boolean b) {
            return !b;
        }
        throw new RastaPanic("!: want Bool, got " + RastaValues.typeName(value));
    }

    @Override
    public abstract boolean executeBoolean(VirtualFrame frame);
}
