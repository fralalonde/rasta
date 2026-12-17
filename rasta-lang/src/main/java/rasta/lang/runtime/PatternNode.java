package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node;

/** One compiled pattern matcher. Bindings write into lexical frame slots. */
public abstract class PatternNode extends Node {

    public abstract boolean match(VirtualFrame frame, Object value);
}
