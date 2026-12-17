package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node;

public final class MatchArm extends Node {

    @Child
    private PatternNode pattern;

    @Child
    private TruthyNode guard;

    @Child
    private RastaNode body;

    public MatchArm(PatternNode pattern, TruthyNode guard, RastaNode body) {
        this.pattern = pattern;
        this.guard = guard;
        this.body = body;
    }

    public boolean tryArm(VirtualFrame frame, Object value) {
        if (!pattern.match(frame, value)) {
            return false;
        }
        if (guard != null && !guard.executeBoolean(frame)) {
            return false;
        }
        return true;
    }

    public RastaNode body() {
        return body;
    }
}
