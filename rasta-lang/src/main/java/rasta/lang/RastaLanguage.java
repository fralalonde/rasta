package rasta.lang;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.TruffleLanguage;
import com.oracle.truffle.api.source.Source;
import rasta.lang.compiler.Resolver;
import rasta.lang.modules.ModuleGraph;
import rasta.lang.nodes.BlockNode;

/**
 * The Rasta language. Boss language for the Truffle engine.
 *
 * <p>Lexical bindings live in Truffle frame slots, closures carry direct
 * CallTargets, and hot arithmetic, calls, pattern matches and control flow use
 * Truffle DSL specializations with unboxed primitive paths.</p>
 */
@TruffleLanguage.Registration(
        id = RastaLanguage.ID,
        name = "Rasta",
        version = "0.0.0",
        defaultMimeType = RastaLanguage.MIME,
        characterMimeTypes = RastaLanguage.MIME)
public final class RastaLanguage extends TruffleLanguage<RastaContext> {

    public static final String ID = "rasta";
    public static final String MIME = "application/x-rasta";
    public static final String EXTENSION = "rasta";

    @Override
    protected RastaContext createContext(Env env) {
        return new RastaContext(env);
    }

    @Override
    protected boolean isThreadAccessAllowed(Thread thread, boolean singleThread) {
        return true;
    }

    @Override
    protected CallTarget parse(ParsingRequest request) throws Exception {
        Source source = request.getSource();
        String sourceName = source.getName();
        String text = source.getCharacters().toString();
        ModuleGraph graph = ModuleGraph.load(sourceName, text);
        Resolver.CompiledProgram compiled;
        if (graph.isPlainSingleFile()) {
            BlockNode program = graph.root.program;
            rasta.lang.types.TypeChecker.check(program, sourceName);
            compiled = new Resolver(this, sourceName).compileProgram(program);
        } else {
            rasta.lang.types.TypeChecker.checkModules(graph);
            compiled = new Resolver(this, sourceName).compileModules(graph);
        }
        return new RastaRootNode(this, sourceName, compiled).getCallTarget();
    }
}
