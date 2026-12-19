package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaBitset;
import rasta.lang.RastaPanic;

@NodeChild("left")
@NodeChild("right")
public abstract class SubNode extends RastaNode {

    @Specialization
    protected long sub(long left, long right) {
        return left - right;
    }

    @Specialization
    protected double sub(long left, double right) {
        return left - right;
    }

    @Specialization
    protected double sub(double left, long right) {
        return left - right;
    }

    @Specialization
    protected double sub(double left, double right) {
        return left - right;
    }

    @Specialization
    protected RastaBitset sub(RastaBitset left, RastaBitset right) {
        return left.difference(right);
    }

    @Specialization
    protected Object sub(Object left, Object right) {
        throw RastaOps.wantNumbers("-", left, right);
    }
}
