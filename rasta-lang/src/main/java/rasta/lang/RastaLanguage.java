package rasta.lang;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.TruffleLanguage;
import com.oracle.truffle.api.source.Source;
import rasta.lang.nodes.BlockNode;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;

/**
 * The Rasta language. Boss language for the Truffle engine.
 *
 * <p>v0 is a bootstrap: Truffle registration, parsing, CallTarget and Context are
 * real. The evaluator beneath is a tree-walk over lexical environments. Frames,
 * DSL specializations and the Hindley-Milner checker come next.</p>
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
    protected CallTarget parse(ParsingRequest request) throws Exception {
        Source source = request.getSource();
        CharSequence chars = source.getCharacters();
        Parser parser = new Parser(new Lexer(chars, source.getName()).tokenize(), source.getName());
        BlockNode program = parser.parseProgram();
        return new RastaRootNode(this, source.getName(), program).getCallTarget();
    }
}
