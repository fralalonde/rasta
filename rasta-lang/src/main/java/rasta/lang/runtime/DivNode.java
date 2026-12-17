package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaPanic;

@NodeChild("left")
@NodeChild("right")
public abstract class DivNode extends RastaNode {

    @Specialization
    protected long div(long left, long right) {
        if (right == 0L) {
            throw new RastaPanic("divide by zero");
        }
        return left / right;
    }

    @Specialization
    protected double div(long left, double right) {
        return left / right;
    }

    @Specialization
    protected double div(double left, long right) {
        return left / right;
    }

    @Specialization
    protected double div(double left, double right) {
        return left / right;
    }

    @Specialization
    protected Object div(Object left, Object right) {
        throw RastaOps.wantNumbers("/", left, right);
    }
}
