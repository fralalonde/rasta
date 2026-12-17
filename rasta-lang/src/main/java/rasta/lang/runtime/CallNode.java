package rasta.lang.runtime;

import com.oracle.truffle.api.CompilerDirectives;
import com.oracle.truffle.api.CompilerDirectives.CompilationFinal;
import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.dsl.Fallback;
import com.oracle.truffle.api.dsl.NodeChild;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.nodes.DirectCallNode;
import com.oracle.truffle.api.nodes.IndirectCallNode;
import rasta.lang.RastaCallable;
import rasta.lang.RastaFunction;
import rasta.lang.RastaPanic;
import rasta.lang.RastaValues;

/** DSL-specialized call with a monomorphic direct target cache and indirect fallback. */
@NodeChild("callee")
@NodeChild("arguments")
public abstract class CallNode extends RastaNode {

    @Child
    private DirectCallNode directCallNode;

    @Child
    private IndirectCallNode indirectCallNode;

    @CompilationFinal
    private CallTarget cachedTarget;

    @Specialization(guards = "fn.isClosure()")
    protected Object callClosure(RastaFunction fn, Object arguments) {
        Object[] callArgs = (Object[]) arguments;
        fn.checkArity(callArgs.length - 1);
        CallTarget target = fn.callTarget();
        if (cachedTarget == null) {
            atomic(() -> {
                if (cachedTarget == null) {
                    CompilerDirectives.transferToInterpreterAndInvalidate();
                    directCallNode = insert(DirectCallNode.create(target));
                    cachedTarget = target;
                }
            });
        }
        callArgs[0] = fn.capturedFrame();
        if (cachedTarget == target) {
            return directCallNode.call(callArgs);
        }
        if (indirectCallNode == null) {
            atomic(() -> {
                if (indirectCallNode == null) {
                    CompilerDirectives.transferToInterpreterAndInvalidate();
                    indirectCallNode = insert(IndirectCallNode.create());
                }
            });
        }
        return indirectCallNode.call(target, callArgs);
    }

    @Specialization(guards = "fn.isBuiltin()")
    protected Object callBuiltin(RastaFunction fn, Object arguments) {
        return fn.callBuiltin((Object[]) arguments);
    }

    @Specialization
    protected Object callCallable(RastaCallable callable, Object arguments) {
        return callable.call((Object[]) arguments);
    }

    @Fallback
    protected Object notCallable(Object callee, Object arguments) {
        throw new RastaPanic("not a fn: " + RastaValues.display(callee));
    }
}
