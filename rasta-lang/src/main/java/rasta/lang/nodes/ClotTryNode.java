package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaClot;
import rasta.lang.RastaClotValue;

/** {@code clot { risky } catch e { heal(e) }}. Only RastaClots are caught. */
public final class ClotTryNode extends ExprNode {

    private final String catchName;

    @Child
    private BlockNode tryBlock;

    @Child
    private BlockNode catchBlock;

    public ClotTryNode(BlockNode tryBlock, String catchName, BlockNode catchBlock) {
        this.tryBlock = tryBlock;
        this.catchName = catchName;
        this.catchBlock = catchBlock;
    }

    @Override
    public Object eval(Env env) {
        try {
            return tryBlock.eval(env);
        } catch (RastaClot clot) {
            Env catchEnv = env.child();
            catchEnv.declare(catchName, new RastaClotValue(clot.getMessage()), false);
            return catchBlock.evalIn(catchEnv);
        }
    }
}
