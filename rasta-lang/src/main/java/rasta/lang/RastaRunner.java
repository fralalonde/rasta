package rasta.lang;

import java.io.OutputStream;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;

/** Small host entry for CLIs and tests. One context, one source, done. */
public final class RastaRunner {

    private RastaRunner() {
    }

    public static Context newContext(OutputStream out, OutputStream err) {
        Context.Builder builder = Context.newBuilder(RastaLanguage.ID)
                .out(out)
                .err(err)
                .option("engine.WarnInterpreterOnly", "false");
        if (Boolean.getBoolean("rasta.allowExperimentalOptions")) {
            builder.allowExperimentalOptions(true);
        }
        return builder.build();
    }

    public static void runSource(String code, String name, OutputStream out, OutputStream err) {
        try (Context context = newContext(out, err)) {
            Source source;
            try {
                source = Source.newBuilder(RastaLanguage.ID, code, name).build();
            } catch (java.io.IOException e) {
                throw new RuntimeException("cannot read source: " + name, e);
            }
            context.eval(source);
        }
    }

}
