package rasta.rastac;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.graalvm.polyglot.PolyglotException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

/**
 * rastac — Rasta compiler front-end.
 * Bootstrap: check syntax, run on the tree-walk evaluator. Bytecode backend later.
 */
public final class Rastac {

    private Rastac() {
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
        switch (args[0]) {
            case "version", "--version", "-v" -> {
                out.println("rastac " + version() + " / Rasta");
                return 0;
            }
            case "check" -> {
                return cmdCheck(args, out, err, cwd);
            }
            case "run" -> {
                return cmdRun(args, out, err, cwd);
            }
            default -> {
                err.println("rastac: don't know '" + args[0] + "'. Try: rastac help");
                return 2;
            }
        }
    }

    private static String version() {
        return RastaVersion.get();
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                rastac — Rasta compiler front-end (bootstrap)

                usage:
                  rastac check <file.rasta>   parse and type check. No run.
                  rastac run <file.rasta>     run on bootstrap evaluator.
                  rastac version              show version
                  rastac help                 this

                Roadmap: JVM bytecode. Blunt.""");
    }

    private static int cmdCheck(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file = resolveFile(args, err, cwd);
        if (file == null) {
            return 2;
        }
        try {
            String code = Files.readString(file, StandardCharsets.UTF_8);
            var program = new Parser(new Lexer(code, file.toString()).tokenize(), file.toString())
                    .parseProgram();
            TypeChecker.check(program, file.toString());
            out.println("irie: " + file.getFileName());
            return 0;
        } catch (RastaSyntaxException e) {
            err.println("error: " + e.getMessage());
            return 1;
        } catch (IOException e) {
            err.println("rastac: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdRun(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file = resolveFile(args, err, cwd);
        if (file == null) {
            return 2;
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
            err.println("rastac: " + e.getMessage());
            return 1;
        }
    }

    private static Path resolveFile(String[] args, PrintStream err, Path cwd) {
        if (args.length < 2) {
            err.println("rastac: " + args[0] + " wants a .rasta file");
            return null;
        }
        Path file = cwd.resolve(args[1]).normalize();
        if (!Files.isRegularFile(file)) {
            err.println("rastac: no such file: " + file);
            return null;
        }
        return file;
    }
}
