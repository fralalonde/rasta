package rasta.lang;

import com.oracle.truffle.api.TruffleLanguage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** One Rasta context. Holds the streams. */
public final class RastaContext {

    private final PrintStream out;
    private final PrintStream err;
    private final InputStream in;
    private BufferedReader reader;

    RastaContext(TruffleLanguage.Env env) {
        this.out = new PrintStream(env.out(), true, StandardCharsets.UTF_8);
        this.err = new PrintStream(env.err(), true, StandardCharsets.UTF_8);
        this.in = env.in();
    }

    public PrintStream out() {
        return out;
    }

    public PrintStream err() {
        return err;
    }

    /** One line from stdin, or unit at end of stream. */
    public Object readLine() {
        try {
            if (reader == null) {
                reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
            String line = reader.readLine();
            return line == null ? RastaValues.UNIT : line;
        } catch (IOException e) {
            throw new RastaPanic("readln: " + e.getMessage());
        }
    }
}
