package rasta.lang;

import com.oracle.truffle.api.TruffleLanguage;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** One Rasta context. Holds the streams. Nothing else yet. */
public final class RastaContext {

    private final PrintStream out;

    RastaContext(TruffleLanguage.Env env) {
        this.out = new PrintStream(env.out(), true, StandardCharsets.UTF_8);
    }

    public PrintStream out() {
        return out;
    }
}
