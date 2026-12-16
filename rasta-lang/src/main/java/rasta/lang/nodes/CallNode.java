package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.Env;
import rasta.lang.RastaValues;

public final class CallNode extends ExprNode {

    @Child
    private ExprNode callee;

    @Children
    private ExprNode[] args;

    public CallNode(ExprNode callee, ExprNode[] args) {
        this.callee = callee;
        this.args = args;
    }

    @Override
    public Object eval(Env env) {
        Object fn = callee.eval(env);
        List<Object> values = new ArrayList<>(args.length);
        for (ExprNode arg : args) {
            values.add(arg.eval(env));
        }
        return RastaValues.call(fn, values, env);
    }
}
