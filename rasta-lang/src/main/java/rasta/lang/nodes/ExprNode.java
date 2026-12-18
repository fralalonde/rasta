package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;

/** Base of every parsed Rasta expression/statement syntax node. */
public abstract class ExprNode extends Node {

    private int line;
    private int column;

    public ExprNode setPosition(int line, int column) {
        this.line = line;
        this.column = column;
        return this;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }
}
