package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaValues;

@NodeChild("left")
@NodeChild("right")
public abstract class AddNode extends RastaNode {

    @Specialization
    protected long add(long left, long right) {
        return left + right;
    }

    @Specialization
    protected double add(long left, double right) {
        return left + right;
    }

    @Specialization
    protected double add(double left, long right) {
        return left + right;
    }

    @Specialization
    protected double add(double left, double right) {
        return left + right;
    }

    @Specialization
    protected String add(String left, Object right) {
        return left + RastaValues.display(right);
    }

    @Specialization
    protected String add(Object left, String right) {
        return RastaValues.display(left) + right;
    }

    @Specialization
    protected Object add(Object left, Object right) {
        throw RastaOps.wantNumbers("+", left, right);
    }
}
