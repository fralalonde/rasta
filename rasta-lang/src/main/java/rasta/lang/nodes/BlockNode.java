package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;

/** Parsed sequence of statements. Value is the last statement's value. */
@NodeInfo(shortName = "block")
public final class BlockNode extends ExprNode {

    private final ExprNode[] statements;

    public BlockNode(ExprNode[] statements) {
        this.statements = statements;
    }

    public ExprNode[] statements() {
        return statements;
    }
}
