package rasta.lang;

import com.oracle.truffle.api.TruffleLanguage;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.RootNode;
import java.util.Map;
import rasta.lang.compiler.Resolver.CompiledProgram;
import rasta.lang.runtime.RastaNode;
import rasta.lang.runtime.SlotRef;

/** Root of a Rasta unit. Runs top-level statements, then calls main() if present. */
public final class RastaRootNode extends RootNode {

    private static final Object[] NO_ARGS = new Object[0];

    private final String name;
    private final int[] builtinSlots;
    private final String[] builtinNames;
    private final SlotRef mainRef;

    @Child
    private RastaNode program;

    private final TruffleLanguage.ContextReference<RastaContext> contextRef =
            TruffleLanguage.ContextReference.create(RastaLanguage.class);

    public RastaRootNode(RastaLanguage language, String name, CompiledProgram compilation) {
        super(language, compilation.descriptor());
        this.name = name;
        this.program = compilation.body();
        this.builtinSlots = compilation.builtinSlots();
        this.builtinNames = compilation.builtinNames();
        this.mainRef = compilation.mainRef();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        RastaContext context = contextRef.get(this);
        Map<String, RastaFunction> builtins = Builtins.create(context);
        for (int i = 0; i < builtinSlots.length; i++) {
            RastaNode.writeSlot(frame, builtinSlots[i], builtins.get(builtinNames[i]));
        }
        Object last = program.execute(frame);
        if (mainRef != null && mainRef.resolved()) {
            int depth = mainRef.depth();
            Object main = depth == 0
                    ? RastaNode.readSlot(frame, 0, mainRef.slot())
                    : readCaptured(frame, depth, mainRef.slot());
            if (main instanceof RastaFunction fn && fn.arity() == 0) {
                last = fn.callFast(new Object[1]);
            }
        }
        return RastaValues.toInterop(last);
    }

    private static Object readCaptured(VirtualFrame frame, int depth, int slot) {
        return RastaNode.readSlot(frame, depth, slot);
    }
}
