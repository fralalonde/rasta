package rasta.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.graalvm.polyglot.PolyglotException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;

/**
 * rasta — the Rasta language interpreter.
 * Runs a source file directly and quickly. Projects, checking, tests, eval, builds,
 * releases, and editor servers live in jah.
 */
public final class RastaCli {

    private RastaCli() {
    }

    public static void main(String[] args) {
        if (System.getProperty("polyglotimpl.DisableClassPathIsolation") == null) {
            System.setProperty("polyglotimpl.DisableClassPathIsolation", "true");
        }
        int code = run(args, System.out, System.err, Path.of("").toAbsolutePath());
        if (code != 0) {
            System.exit(code);
        }
    }

    public static int run(String[] args, PrintStream out, PrintStream err, Path cwd) {
        if (args.length == 0 || "help".equals(args[0]) || "-h".equals(args[0]) || "--help".equals(args[0])) {
            printUsage(out);
            return 0;
        }
        return switch (args[0]) {
            case "version", "--version", "-v" -> {
                out.println("rasta " + RastaVersion.get() + " / Rasta");
                yield 0;
            }
            default -> {
                if (args[0].startsWith("-")) {
                    err.println("rasta: unknown option '" + args[0] + "'. Try: rasta help");
                    yield 2;
                }
                yield cmdRun(args, out, err, cwd);
            }
        };
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                rasta — Rasta language interpreter

                usage:
                  rasta <file.rasta>   run a source file
                  rasta version        show version
                  rasta help           this

                `jah` provides projects, run, check, test, eval, build, release, and editor servers.""");
    }

    private static int cmdRun(String[] args, PrintStream out, PrintStream err, Path cwd) {
        if (args.length > 1) {
            err.println("rasta: expected one source file");
            return 2;
        }
        Path file = cwd.resolve(args[0]).normalize();
        if (!Files.isRegularFile(file)) {
            err.println("rasta: no such file: " + file);
            return 1;
        }
        try {
            String code = Files.readString(file, StandardCharsets.UTF_8);
            RastaRunner.runSource(code, file.toString(), out, err);
            out.flush();
            return 0;
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        } catch (IOException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
    }
}
