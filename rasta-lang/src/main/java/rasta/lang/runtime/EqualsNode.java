package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaEnumValue;

@NodeChild("left")
@NodeChild("right")
public abstract class EqualsNode extends RastaNode {

    @Specialization
    protected boolean eq(long left, long right) {
        return left == right;
    }

    @Specialization
    protected boolean eq(double left, double right) {
        return left == right;
    }

    @Specialization
    protected boolean eq(long left, double right) {
        return left == right;
    }

    @Specialization
    protected boolean eq(double left, long right) {
        return left == right;
    }

    @Specialization
    protected boolean eq(String left, String right) {
        return left.equals(right);
    }

    @Specialization
    protected boolean eq(boolean left, boolean right) {
        return left == right;
    }

    @Specialization
    protected boolean eq(RastaEnumValue left, RastaEnumValue right) {
        return RastaOps.equal(left, right);
    }

    @Specialization
    protected boolean eq(Object left, Object right) {
        return RastaOps.equal(left, right);
    }

    @Override
    public abstract boolean executeBoolean(VirtualFrame frame);
}
