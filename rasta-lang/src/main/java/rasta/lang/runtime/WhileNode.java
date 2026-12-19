package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.BreakSignal;
import rasta.lang.ContinueSignal;
import rasta.lang.RastaValues;

/** Loop while condition is truthy; result is unit. */
public final class WhileNode extends RastaNode {

    @Child
    private TruthyNode condition;

    @Child
    private RastaNode body;

    public WhileNode(TruthyNode condition, RastaNode body) {
        this.condition = condition;
        this.body = body;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        while (condition.executeBoolean(frame)) {
            try {
                body.execute(frame);
            } catch (ContinueSignal ignored) {
                continue;
            } catch (BreakSignal ignored) {
                break;
            }
        }
        return RastaValues.UNIT;
    }
}
