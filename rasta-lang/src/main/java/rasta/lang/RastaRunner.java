package rasta.lang;

import java.io.OutputStream;
import java.util.List;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;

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
        runSource(code, name, out, err, List.of());
    }

    public static void runSource(String code, String name, OutputStream out, OutputStream err,
            List<String> args) {
        RastaScript.Frame previous = RastaScript.enter(name, args);
        try (Context context = newContext(out, err)) {
            try {
                context.eval(source(code, name));
            } catch (PolyglotException e) {
                propagateExit(e);
                throw e;
            }
        } finally {
            RastaScript.restore(previous);
        }
    }

    /**
     * Run source text and return its rendered top-level result, or null when the
     * program produced unit. Used by the stdin REPL to print expression values.
     */
    public static String evalSourceForDisplay(String code, String name,
            OutputStream out, OutputStream err) {
        RastaScript.Frame previous = RastaScript.enter(name, List.of());
        try (Context context = newContext(out, err)) {
            try {
                Value value = context.eval(source(code, name));
                if (value.isString() || value.isNumber() || value.isBoolean()) {
                    return value.toString();
                }
                return null;
            } catch (PolyglotException e) {
                propagateExit(e);
                throw e;
            }
        } finally {
            RastaScript.restore(previous);
        }
    }

    private static void propagateExit(PolyglotException e) {
        if (e.isGuestException()) {
            Value guest = e.getGuestObject();
            if (guest != null && guest.hasMember("exitCode")) {
                throw new RastaExit(guest.getMember("exitCode").asInt());
            }
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof RastaExit exit) {
                throw exit;
            }
        }
    }

    private static Source source(String code, String name) {
        try {
            return Source.newBuilder(RastaLanguage.ID, code, name).build();
        } catch (java.io.IOException e) {
            throw new RuntimeException("cannot read source: " + name, e);
        }
    }
}
