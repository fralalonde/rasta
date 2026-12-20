package rasta.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.graalvm.polyglot.PolyglotException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaModules;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;
import rasta.lang.parser.RastaSyntaxException;

/**
 * rasta — the primary Rasta interpreter command.
 * Runs a source file, project entry, checks types, runs tests, or evals source text.
 */
public final class RastaCli {

    private static final Pattern ENTRY = Pattern.compile(
            "(?m)^\\s*entry\\s+\"([^\"]+)\"");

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
        if (args.length == 0) {
            try {
                if (hasEntry(cwd)) {
                    return cmdRun(args, out, err, cwd);
                }
            } catch (IOException ignored) {
                // Fall through to help when the project manifest cannot be read.
            }
            printUsage(out);
            return 0;
        }
        if ("help".equals(args[0]) || "-h".equals(args[0]) || "--help".equals(args[0])) {
            printUsage(out);
            return 0;
        }
        return switch (args[0]) {
            case "version", "--version", "-v" -> {
                out.println("rasta " + RastaVersion.get() + " / Rasta");
                yield 0;
            }
            case "run" -> cmdRun(slice(args), out, err, cwd);
            case "check" -> cmdCheck(slice(args), out, err, cwd);
            case "test" -> cmdTest(slice(args), out, err, cwd);
            case "eval", "-e" -> cmdEval(slice(args), out, err, cwd);
            default -> {
                if (args[0].startsWith("-")) {
                    err.println("rasta: unknown option '" + args[0] + "'. Try: rasta help");
                    yield 2;
                }
                yield cmdRun(args, out, err, cwd);
            }
        };
    }

    private static boolean hasEntry(Path cwd) throws IOException {
        if (manifestEntry(cwd) != null) {
            return true;
        }
        Path fallback = cwd.resolve("src").resolve("main.rasta");
        return Files.isRegularFile(fallback);
    }

    private static String[] slice(String[] args) {
        if (args.length <= 1) {
            return new String[0];
        }
        String[] rest = new String[args.length - 1];
        System.arraycopy(args, 1, rest, 0, rest.length);
        return rest;
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                rasta — Rasta language interpreter

                usage:
                  rasta <file.rasta>              run a source file
                  rasta run [file.rasta | dir]    run a file or a Jahfile project entry
                  rasta check [file.rasta | dir]  parse and type check. No run.
                  rasta test [file.rasta | dir]   run tests (tests/**/*.rasta or *_test.rasta)
                  rasta eval <code>              run source text
                  rasta version                   show version
                  rasta help                      this

                `jah` is the build tool, `rastac` the compiler front-end, and `rasta-lsp` the server.""");
    }

    private static int cmdRun(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(args, cwd);
        } catch (IOException | IllegalArgumentException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
        if (file == null || !Files.isRegularFile(file)) {
            err.println("rasta: no such file: " + (file == null ? String.join(" ", args) : file));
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

    private static int cmdCheck(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(args, cwd);
        } catch (IOException | IllegalArgumentException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
        if (file == null || !Files.isRegularFile(file)) {
            err.println("rasta: no file to check");
            return 1;
        }
        try {
            RastaModules.checkFile(file);
            out.println("irie: " + file.getFileName());
            return 0;
        } catch (RastaSyntaxException e) {
            err.println("error: " + e.getMessage());
            return 1;
        } catch (IOException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdEval(String[] args, PrintStream out, PrintStream err, Path cwd) {
        if (args.length == 0) {
            err.println("rasta: eval wants source text");
            return 2;
        }
        try {
            RastaRunner.runSource(args[0], "<eval>", out, err);
            out.flush();
            return 0;
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        }
    }

    private static int cmdTest(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path target = args.length >= 1 ? cwd.resolve(args[0]).normalize() : cwd;
        List<Path> tests = new ArrayList<>();
        if (Files.isRegularFile(target)) {
            tests.add(target);
        } else if (Files.isDirectory(target)) {
            Path testsDir = target.resolve("tests");
            Path root = Files.isDirectory(testsDir) ? testsDir : target;
            try (var stream = Files.walk(root)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(
                                root == testsDir ? ".rasta" : "_test.rasta"))
                        .sorted()
                        .forEach(tests::add);
            } catch (IOException e) {
                err.println("rasta: " + e.getMessage());
                return 1;
            }
        } else {
            err.println("rasta: no such file: " + target);
            return 1;
        }
        if (tests.isEmpty()) {
            err.println("rasta: no tests found");
            return 1;
        }
        int failed = 0;
        for (Path file : tests) {
            String label = testLabel(cwd, file);
            try {
                String code = Files.readString(file, StandardCharsets.UTF_8);
                RastaRunner.runSource(code, file.toString(), out, err);
                out.flush();
                out.println("ok: " + label);
            } catch (PolyglotException e) {
                err.println("not ok: " + label);
                err.println(RastaErrors.format(e));
                failed++;
            } catch (IOException e) {
                err.println("not ok: " + label);
                err.println("rasta: " + e.getMessage());
                failed++;
            }
        }
        if (failed > 0) {
            err.println("rasta: " + failed + " of " + tests.size() + " tests failed");
            return 1;
        }
        out.println("irie: " + tests.size() + " tests passed");
        return 0;
    }

    private static String testLabel(Path cwd, Path file) {
        try {
            Path base = cwd.toAbsolutePath().normalize();
            Path absolute = file.toAbsolutePath().normalize();
            if (absolute.startsWith(base)) {
                return base.relativize(absolute).toString().replace('\\', '/');
            }
        } catch (IllegalArgumentException ignored) {
            // fall through to the file name
        }
        return file.getFileName().toString();
    }

    private static Path resolveEntry(String[] args, Path cwd) throws IOException {
        Path target = args.length >= 1 ? cwd.resolve(args[0]).normalize() : cwd;
        if (Files.isDirectory(target)) {
            Path entry = manifestEntry(target);
            if (entry == null) {
                entry = target.resolve("src").resolve("main.rasta");
            }
            if (!Files.isRegularFile(entry)) {
                throw new IOException("no source entry in " + target
                        + " (want src/main.rasta or Jahfile entry)");
            }
            return entry.normalize();
        }
        return target;
    }

    private static Path manifestEntry(Path dir) throws IOException {
        for (String name : List.of("Jahfile", "Jahfile.kdl")) {
            Path manifest = dir.resolve(name);
            if (!Files.isRegularFile(manifest)) {
                continue;
            }
            String text = Files.readString(manifest, StandardCharsets.UTF_8);
            Matcher matcher = ENTRY.matcher(text);
            if (matcher.find()) {
                return dir.resolve(matcher.group(1)).normalize();
            }
        }
        return null;
    }
}
