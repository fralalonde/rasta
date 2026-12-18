package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.types.TypeSyntax;

/** {@code expr is T}: runtime tag test. */
public final class IsNode extends RastaNode {

    @Child
    private RastaNode inner;

    private final TypeSyntax type;

    public IsNode(RastaNode inner, TypeSyntax type) {
        this.inner = inner;
        this.type = type;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        return RuntimeTypeTest.matches(inner.execute(frame), type);
    }

    @Override
    public boolean executeBoolean(VirtualFrame frame) {
        return RuntimeTypeTest.matches(inner.execute(frame), type);
    }
}
