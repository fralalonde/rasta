package rasta.cli;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.graalvm.polyglot.PolyglotException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;

/**
 * rasta — the fast Rasta language interpreter.
 * Runs a source file, evaluates command text with -c/--command, or starts a REPL
 * on stdin. Project management, checks, tests, builds, releases, and editor servers
 * live in jah.
 */
public final class RastaCli {

    private RastaCli() {
    }

    public static void main(String[] args) {
        if (System.getProperty("polyglotimpl.DisableClassPathIsolation") == null) {
            System.setProperty("polyglotimpl.DisableClassPathIsolation", "true");
        }
        boolean interactive = System.console() != null;
        int code = run(args, System.in, System.out, System.err,
                Path.of("").toAbsolutePath(), interactive);
        if (code != 0) {
            System.exit(code);
        }
    }

    /** Testable entry point with piped stdin (no interactive prompt). */
    public static int run(String[] args, PrintStream out, PrintStream err, Path cwd) {
        return run(args, System.in, out, err, cwd, false);
    }

    public static int run(String[] args, InputStream in, PrintStream out, PrintStream err,
            Path cwd, boolean interactive) {
        if (args.length == 0) {
            return cmdRepl(in, out, err, cwd, interactive);
        }
        if ("help".equals(args[0]) || "-h".equals(args[0]) || "--help".equals(args[0])) {
            printUsage(out);
            return 0;
        }
        if ("-c".equals(args[0]) || "--command".equals(args[0])) {
            if (args.length != 2) {
                err.println("rasta: " + args[0] + " wants one source string");
                return 2;
            }
            return cmdCommand(args[1], out, err);
        }
        if (args[0].startsWith("--command=")) {
            if (args.length != 1) {
                err.println("rasta: --command wants one source string");
                return 2;
            }
            return cmdCommand(args[0].substring("--command=".length()), out, err);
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
                yield cmdRunFile(args, out, err, cwd);
            }
        };
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                rasta — Rasta language interpreter

                usage:
                  rasta <file.rasta>             run a source file
                  rasta -c, --command <code>    run source text
                  rasta                         start REPL on stdin
                  rasta version                 show version
                  rasta help                    this

                `jah` provides projects, check, test, build, release, and editor servers.""");
    }

    private static int cmdRunFile(String[] args, PrintStream out, PrintStream err, Path cwd) {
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

    private static int cmdCommand(String code, PrintStream out, PrintStream err) {
        try {
            RastaRunner.runSource(code, "<command>", out, err);
            out.flush();
            return 0;
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        }
    }

    private static int cmdRepl(InputStream in, PrintStream out, PrintStream err, Path cwd,
            boolean interactive) {
        if (!interactive) {
            return cmdPipedStdin(in, out, err);
        }
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder declarations = new StringBuilder();
        StringBuilder buffer = new StringBuilder();
        try {
            while (true) {
                out.print(buffer.length() == 0 ? "rasta> " : "...> ");
                out.flush();
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                if (buffer.length() == 0 && line.trim().isEmpty()) {
                    continue;
                }
                if (buffer.length() > 0) {
                    buffer.append('\n');
                }
                buffer.append(line);
                if (hasOpenDelimiters(buffer)) {
                    continue;
                }
                String chunk = buffer.toString();
                buffer.setLength(0);
                evalReplChunk(chunk, declarations, out, err);
            }
            if (buffer.length() > 0) {
                evalReplChunk(buffer.toString(), declarations, out, err);
            }
            out.println();
            out.flush();
            return 0;
        } catch (IOException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdPipedStdin(InputStream in, PrintStream out, PrintStream err) {
        try {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String result = RastaRunner.evalSourceForDisplay(code, "<stdin>", out, err);
            if (result != null) {
                out.println(result);
            }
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

    private static void evalReplChunk(String chunk, StringBuilder declarations,
            PrintStream out, PrintStream err) {
        String combined = declarations.length() == 0
                ? chunk
                : declarations + "\n" + chunk;
        try {
            if (isDeclarationChunk(chunk)) {
                RastaRunner.runSource(combined, "<repl>", new ByteArrayOutputStream(), err);
                if (declarations.length() > 0) {
                    declarations.append('\n');
                }
                declarations.append(chunk);
            } else {
                String result = RastaRunner.evalSourceForDisplay(combined, "<repl>", out, err);
                if (result != null) {
                    out.println(result);
                }
                out.flush();
            }
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            err.flush();
        }
    }

    private static boolean isDeclarationChunk(String code) {
        int index = skipTrivia(code, 0);
        String keyword = readWord(code, index);
        if ("pub".equals(keyword)) {
            index = skipTrivia(code, index + keyword.length());
            keyword = readWord(code, index);
        }
        return switch (keyword) {
            case "fn", "let", "mut", "struct", "union", "enum",
                 "trait", "interface", "give", "use" -> true;
            default -> false;
        };
    }

    private static int skipTrivia(String text, int index) {
        int length = text.length();
        while (index < length) {
            char c = text.charAt(index);
            if (Character.isWhitespace(c)) {
                index++;
            } else if (c == '/' && index + 1 < length && text.charAt(index + 1) == '/') {
                index += 2;
                while (index < length && text.charAt(index) != '\n') {
                    index++;
                }
            } else if (c == '/' && index + 1 < length && text.charAt(index + 1) == '*') {
                index += 2;
                while (index + 1 < length
                        && !(text.charAt(index) == '*' && text.charAt(index + 1) == '/')) {
                    index++;
                }
                index = Math.min(length, index + 2);
            } else {
                break;
            }
        }
        return index;
    }

    private static String readWord(String text, int index) {
        int start = index;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (Character.isLetterOrDigit(c) || c == '_') {
                index++;
            } else {
                break;
            }
        }
        return text.substring(start, index);
    }

    private static boolean hasOpenDelimiters(CharSequence code) {
        int depth = 0;
        boolean inString = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            char next = i + 1 < code.length() ? code.charAt(i + 1) : '\0';
            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '/' && next == '/') {
                inLineComment = true;
                i++;
            } else if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
            } else if (c == '"') {
                inString = true;
            } else if (c == '(' || c == '{' || c == '[') {
                depth++;
            } else if (c == ')' || c == '}' || c == ']') {
                depth--;
            }
        }
        return depth > 0;
    }
}
