package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.NodeInfo;

/** Parsed sequence of statements. Value is the last statement's value. */
@NodeInfo(shortName = "block")
public final class BlockNode extends ExprNode {

    private final ExprNode[] statements;
    private final int[] statementLines;
    private final int[] statementColumns;

    public BlockNode(ExprNode[] statements) {
        this(statements, null, null);
    }

    public BlockNode(ExprNode[] statements, int[] statementLines, int[] statementColumns) {
        this.statements = statements;
        this.statementLines = new int[statements.length];
        this.statementColumns = new int[statements.length];
        for (int i = 0; i < statements.length; i++) {
            this.statementLines[i] = statementLines != null && i < statementLines.length
                    ? statementLines[i] : statements[i].line();
            this.statementColumns[i] = statementColumns != null && i < statementColumns.length
                    ? statementColumns[i] : statements[i].column();
        }
    }

    public ExprNode[] statements() {
        return statements;
    }

    public int statementLine(int index) {
        return statementLines[index];
    }

    public int statementColumn(int index) {
        return statementColumns[index];
    }
}
