package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.NodeField;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaEnumValue;

@NodeChild("left")
@NodeChild("right")
@NodeField(name = "operator", type = String.class)
public abstract class CompareNode extends RastaNode {

    protected abstract String getOperator();

    @Specialization
    protected boolean compare(long left, long right) {
        return RastaOps.compareLong(left, right, getOperator());
    }

    @Specialization
    protected boolean compare(double left, double right) {
        return RastaOps.compareDouble(left, right, getOperator());
    }

    @Specialization
    protected boolean compare(long left, double right) {
        return RastaOps.compareDouble((double) left, right, getOperator());
    }

    @Specialization
    protected boolean compare(double left, long right) {
        return RastaOps.compareDouble(left, (double) right, getOperator());
    }

    @Specialization
    protected boolean compare(String left, String right) {
        return RastaOps.compareString(left, right, getOperator());
    }

    @Specialization
    protected boolean compare(RastaEnumValue left, RastaEnumValue right) {
        return RastaOps.compareEnum(left, right, getOperator());
    }

    @Specialization
    protected boolean compare(Object left, Object right) {
        return RastaOps.compare(left, right, getOperator());
    }

    @Override
    public abstract boolean executeBoolean(VirtualFrame frame);
}
