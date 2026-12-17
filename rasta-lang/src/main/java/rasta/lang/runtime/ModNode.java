package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaPanic;

@NodeChild("left")
@NodeChild("right")
public abstract class ModNode extends RastaNode {

    @Specialization
    protected long mod(long left, long right) {
        if (right == 0L) {
            throw new RastaPanic("modulo by zero");
        }
        return left % right;
    }

    @Specialization
    protected double mod(long left, double right) {
        return left % right;
    }

    @Specialization
    protected double mod(double left, long right) {
        return left % right;
    }

    @Specialization
    protected double mod(double left, double right) {
        return left % right;
    }

    @Specialization
    protected Object mod(Object left, Object right) {
        throw RastaOps.wantNumbers("%", left, right);
    }
}
