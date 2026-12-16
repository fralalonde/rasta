package rasta.lang;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Value;

/** Test helper. One context, captured output, no fuss. */
final class RastaTestSupport {

    private RastaTestSupport() {
    }

    static <T> T eval(String code, Function<Value, T> read) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Context context = newContext(out)) {
            Value value = context.eval(RastaLanguage.ID, code);
            return read.apply(value);
        }
    }

    static long evalLong(String code) {
        return eval(code, Value::asLong);
    }

    static String evalText(String code) {
        return eval(code, Value::asString);
    }

    static boolean evalBool(String code) {
        return eval(code, Value::asBoolean);
    }

    static String output(String code) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Context context = newContext(out)) {
            context.eval(RastaLanguage.ID, code);
        }
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
    }

    private static Context newContext(ByteArrayOutputStream out) {
        return Context.newBuilder(RastaLanguage.ID)
                .out(out)
                .err(out)
                .option("engine.WarnInterpreterOnly", "false")
                .build();
    }
}
