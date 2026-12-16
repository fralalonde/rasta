package rasta.lang;

import com.oracle.truffle.api.TruffleLanguage;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import com.oracle.truffle.api.nodes.RootNode;
import java.util.List;
import rasta.lang.nodes.BlockNode;

/** Root of a Rasta unit. Runs top-level statements, then calls main() if present. */
public final class RastaRootNode extends RootNode {

    private final String name;

    @Child
    private BlockNode program;

    private final TruffleLanguage.ContextReference<RastaContext> contextRef =
            TruffleLanguage.ContextReference.create(RastaLanguage.class);

    public RastaRootNode(RastaLanguage language, String name, BlockNode program) {
        super(language);
        this.name = name;
        this.program = program;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Env env = new Env(contextRef.get(this));
        Builtins.install(env);
        Object last = program.evalIn(env);
        Object main = env.lookupOrNull("main");
        if (main instanceof RastaFunction fn && fn.arity() == 0) {
            last = fn.call(List.of(), env);
        }
        return RastaValues.toInterop(last);
    }
}
