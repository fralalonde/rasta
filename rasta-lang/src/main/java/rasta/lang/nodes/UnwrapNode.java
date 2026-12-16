package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.Env;
import rasta.lang.RastaErr;
import rasta.lang.RastaJavaObject;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/**
 * {@code expr!} — unwrap the success value from an anonymous union. An Err value
 * panics; its payload (including a foreign Exception value) becomes the panic reason.
 */
public final class UnwrapNode extends ExprNode {

    @Child
    private ExprNode inner;

    public UnwrapNode(ExprNode inner) {
        this.inner = inner;
    }

    @Override
    public Object eval(Env env) {
        Object value = inner.eval(env);
        if (value instanceof RastaErr err) {
            Object payload = err.value();
            String message;
            if (payload instanceof String s) {
                message = s;
            } else if (payload instanceof RastaJavaObject jo && jo.target() instanceof Throwable throwable) {
                message = throwable.toString();
            } else {
                message = RastaValues.display(payload);
            }
            throw new RastaPanic(message);
        }
        return value;
    }
}
