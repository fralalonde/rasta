package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node.Children;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.Env;
import rasta.lang.RastaTuple;

/** {@code (a, b, c)} — tuple value. Access with .0, .1, ... */
public final class TupleNode extends ExprNode {

    @Children
    private ExprNode[] items;

    public TupleNode(ExprNode[] items) {
        this.items = items;
    }

    @Override
    public Object eval(Env env) {
        List<Object> values = new ArrayList<>(items.length);
        for (ExprNode item : items) {
            values.add(item.eval(env));
        }
        return new RastaTuple(values);
    }
}
