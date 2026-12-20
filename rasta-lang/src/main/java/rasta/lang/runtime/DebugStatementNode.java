package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaSourceLocation;
import rasta.lang.debug.RastaDebugger;

/** Lightweight debugger hook emitted before a statement only while debug hooks are on. */
public final class DebugStatementNode extends RastaNode {

    private final String source;
    private final int line;
    private final int column;

    @Child
    private RastaNode statement;

    public DebugStatementNode(RastaNode statement, String source, int line, int column) {
        this.statement = statement;
        this.source = source;
        this.line = line;
        this.column = column;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        RastaDebugger.statement(new RastaSourceLocation(source, line, column));
        return statement.execute(frame);
    }
}
