package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaPanic;

@NodeChild("left")
@NodeChild("right")
public abstract class MulNode extends RastaNode {

    @Specialization
    protected long mul(long left, long right) {
        return left * right;
    }

    @Specialization
    protected double mul(long left, double right) {
        return left * right;
    }

    @Specialization
    protected double mul(double left, long right) {
        return left * right;
    }

    @Specialization
    protected double mul(double left, double right) {
        return left * right;
    }

    @Specialization
    protected Object mul(Object left, Object right) {
        throw RastaOps.wantNumbers("*", left, right);
    }
}
