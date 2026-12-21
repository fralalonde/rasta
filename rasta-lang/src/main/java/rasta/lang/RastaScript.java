package rasta.lang;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

/** Launch context for the current Rasta script (source path and arguments). */
public final class RastaScript {

    public record Frame(String sourceName, List<String> args) {
    }

    private static final ThreadLocal<Frame> CURRENT = new ThreadLocal<>();

    private RastaScript() {
    }

    public static Frame enter(String sourceName, List<String> args) {
        Frame previous = CURRENT.get();
        CURRENT.set(new Frame(sourceName == null ? "" : sourceName,
                args == null ? List.of() : List.copyOf(args)));
        return previous;
    }

    public static void restore(Frame frame) {
        if (frame == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(frame);
        }
    }

    public static String sourceName() {
        Frame frame = CURRENT.get();
        return frame == null ? "" : frame.sourceName();
    }

    public static List<String> args() {
        Frame frame = CURRENT.get();
        return frame == null ? List.of() : frame.args();
    }

    public static Path path() {
        String source = sourceName();
        try {
            if (!source.isEmpty()) {
                return Path.of(source).toAbsolutePath().normalize();
            }
        } catch (InvalidPathException ignored) {
            // fall through to working directory
        }
        return Path.of("").toAbsolutePath().normalize();
    }
}
