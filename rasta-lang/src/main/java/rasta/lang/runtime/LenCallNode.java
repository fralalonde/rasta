package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.RastaBytes;
import rasta.lang.RastaCallable;
import rasta.lang.RastaFunction;
import rasta.lang.RastaPanic;
import rasta.lang.RastaTuple;
import rasta.lang.RastaValues;

/** Fast postfix .len() on Text and Tuple values, with exact fallback otherwise. */
public final class LenCallNode extends RastaNode {

    private final SlotRef methodRef;

    @Child
    private RastaNode base;

    public LenCallNode(SlotRef methodRef, RastaNode base) {
        this.methodRef = methodRef;
        this.base = base;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object value = base.execute(frame);
        if (value instanceof String text) {
            return (long) text.length();
        }
        if (value instanceof RastaTuple tuple) {
            return (long) tuple.items().size();
        }
        if (value instanceof RastaBytes bytes) {
            return (long) bytes.length();
        }
        Object callee = FieldNode.resolveValue(frame, value, "len", methodRef,
                new RastaTraitRegistry(), sourceLocation());
        Object[] callArgs = new Object[1];
        if (callee instanceof RastaFunction fn) {
            if (fn.isClosure()) {
                callArgs[0] = fn.capturedFrame();
                return fn.callFast(callArgs);
            }
            return fn.callBuiltin(callArgs);
        }
        if (callee instanceof RastaCallable callable) {
            return callable.call(callArgs);
        }
        throw panic("not a fn: " + RastaValues.display(callee));
    }
}
