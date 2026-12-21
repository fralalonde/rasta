package rasta.lang.runtime;

import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import rasta.lang.RastaBytes;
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
    protected RastaBytes add(RastaBytes left, RastaBytes right) {
        byte[] a = left.raw();
        byte[] b = right.raw();
        byte[] joined = new byte[a.length + b.length];
        System.arraycopy(a, 0, joined, 0, a.length);
        System.arraycopy(b, 0, joined, a.length, b.length);
        return new RastaBytes(joined);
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
