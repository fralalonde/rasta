package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node;
import rasta.lang.RastaPanic;
import rasta.lang.RastaSourceLocation;

/** One compiled pattern matcher. Bindings write into lexical frame slots. */
public abstract class PatternNode extends Node {

    private RastaSourceLocation sourceLocation;

    public abstract boolean match(VirtualFrame frame, Object value);

    public final PatternNode locatedAt(RastaSourceLocation location) {
        this.sourceLocation = location;
        return this;
    }

    public final RastaSourceLocation sourceLocation() {
        return sourceLocation;
    }

    protected final RastaPanic panic(String message) {
        return new RastaPanic(message, sourceLocation);
    }
}
