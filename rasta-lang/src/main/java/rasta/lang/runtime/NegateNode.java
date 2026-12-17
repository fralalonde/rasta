package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

@NodeChild("operand")
public abstract class NegateNode extends RastaNode {

    @Specialization
    protected long negate(long value) {
        return -value;
    }

    @Specialization
    protected double negate(double value) {
        return -value;
    }

    @Specialization
    protected Object negate(Object value) {
        throw new RastaPanic("-: want number, got " + RastaValues.typeName(value));
    }
}
