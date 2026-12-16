package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaErr;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaJavaRuntime;

/**
 * {@code expr?} — foreign call suffix catching unchecked Java RuntimeExceptions as
 * {@code Err} values. Checked exceptions already arrive as Err from the bridge.
 * Errors/Throwables still panic.
 */
public final class QuestionNode extends ExprNode {

    @Child
    private ExprNode inner;

    public QuestionNode(ExprNode inner) {
        this.inner = inner;
    }

    @Override
    public Object eval(Env env) {
        try {
            return inner.eval(env);
        } catch (RastaJavaRuntime runtime) {
            return new RastaErr(new RastaJavaObject(runtime.throwable()));
        }
    }
}
