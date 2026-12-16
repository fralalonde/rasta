package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;
import rasta.lang.Env;

/** Base of every Rasta expression/statement node. */
public abstract class ExprNode extends Node {

    public abstract Object eval(Env env);
}
