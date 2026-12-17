package rasta.lang.runtime;

import com.oracle.truffle.api.nodes.ExplodeLoop;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node.Children;
import rasta.lang.RastaPanic;

public final class MatchNode extends RastaNode {

    @Child
    private RastaNode subject;

    @Children
    private final MatchArm[] arms;

    public MatchNode(RastaNode subject, MatchArm[] arms) {
        this.subject = subject;
        this.arms = arms;
    }

    @Override
    @ExplodeLoop
    public Object execute(VirtualFrame frame) {
        Object value = subject.execute(frame);
        for (MatchArm arm : arms) {
            if (arm.tryArm(frame, value)) {
                return arm.body().execute(frame);
            }
        }
        throw new RastaPanic("match: no arm matched");
    }
}
