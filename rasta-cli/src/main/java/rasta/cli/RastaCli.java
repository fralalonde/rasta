package rasta.cli;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.graalvm.polyglot.PolyglotException;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Unmatched;
import rasta.lang.RastaErrors;
import rasta.lang.RastaExit;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;

/**
 * rasta — the fast Rasta language interpreter.
 * Runs a source file, evaluates command text with -c/--command, or starts a REPL
 * on stdin. Project management, checks, tests, builds, releases, and editor servers
 * live in jah.
 */
@Command(
        name = "rasta",
        description = "Rasta language interpreter: run a source file, evaluate command text, or start a stdin REPL.",
        subcommands = {
                RastaCli.VersionCommand.class,
                CommandLine.HelpCommand.class
        },
        synopsisHeading = "Usage: ",
        descriptionHeading = "%n",
        optionListHeading = "%nOptions:%n",
        parameterListHeading = "%nParameters:%n",
        commandListHeading = "%nCommands:%n",
        footerHeading = "%nExamples:%n",
        footer = {
                "  rasta hello.rasta",
                "  rasta -c 'print(6 * 7)'",
                "  printf 'print(6 * 8)\\n' | rasta",
                "  rasta",
                "",
                "`jah` provides projects, check, test, build, release, and editor servers."
        },
        versionProvider = RastaCli.VersionProvider.class)
public final class RastaCli implements Callable<Integer> {

    private static final Set<String> JAH_COMMANDS = Set.of(
            "run", "check", "test", "new", "build", "serve", "debug", "release");

    @Spec
    CommandSpec spec;

    @Option(names = {"-h", "--help"}, usageHelp = true,
            description = "Show this help message and exit.")
    boolean helpRequested;

    @Option(names = {"-v", "-V", "--version"}, versionHelp = true,
            description = "Print version information and exit.")
    boolean versionRequested;

    @Option(names = {"-c", "--command"}, paramLabel = "CODE",
            description = "Execute source text.")
    String command;

    @Parameters(index = "0", arity = "0..1", paramLabel = "FILE",
            description = "Run a .rasta source file.")
    String file;

    @Unmatched
    List<String> unmatched = new ArrayList<>();

    private final Path cwd;
    private final InputStream in;
    private final PrintStream out;
    private final PrintStream err;
    private final boolean interactive;
    private String[] scriptArgs = new String[0];

    private RastaCli(Path cwd, InputStream in, PrintStream out, PrintStream err, boolean interactive) {
        this.cwd = cwd;
        this.in = in;
        this.out = out;
        this.err = err;
        this.interactive = interactive;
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
        RastaCli command = new RastaCli(cwd, in, out, err, interactive);
        if (args.length > 1 && !args[0].startsWith("-")
                && !"version".equals(args[0]) && !"help".equals(args[0])) {
            command.scriptArgs = java.util.Arrays.copyOfRange(args, 1, args.length);
            args = new String[] {args[0]};
        }
        CommandLine cli = new CommandLine(command);
        cli.setOut(new PrintWriter(out, true));
        cli.setErr(new PrintWriter(err, true));
        cli.setUnmatchedArgumentsAllowed(true);
        cli.setParameterExceptionHandler((ex, commandArgs) -> {
            PrintWriter error = ex.getCommandLine().getErr();
            error.println("rasta: " + ex.getMessage());
            error.println();
            ex.getCommandLine().usage(error);
            error.println();
            error.println("Run 'rasta help' for usage.");
            error.flush();
            return 2;
        });
        cli.setExecutionExceptionHandler((ex, commandLine, parseResult) -> {
            PrintWriter error = commandLine.getErr();
            error.println("rasta: " + (ex.getMessage() == null ? ex : ex.getMessage()));
            error.flush();
            return 1;
        });
        return cli.execute(args);
    }

    @Override
    public Integer call() {
        String unknownOption = file != null && file.startsWith("-") ? file
                : (!unmatched.isEmpty() && unmatched.get(0).startsWith("-") ? unmatched.get(0) : null);
        if (unknownOption != null) {
            err.println("rasta: unknown option '" + unknownOption + "'. Try: rasta help");
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        if (command != null && file != null) {
            err.println("rasta: --command cannot be combined with a source file");
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        if (scriptArgs.length > 0 && file != null && command == null) {
            Path scriptPath = cwd.resolve(file).normalize();
            if (!Files.isRegularFile(scriptPath) && JAH_COMMANDS.contains(file)) {
                return unknownCommandHint(file, List.of(scriptArgs));
            }
            if (!Files.isRegularFile(scriptPath) && "eval".equals(file)) {
                return runFile(file, List.of(scriptArgs));
            }
            return runFile(file, List.of(scriptArgs));
        }
        if (!unmatched.isEmpty()) {
            if (file != null && command == null
                    && Files.isRegularFile(cwd.resolve(file).normalize())) {
                return runFile(file, List.copyOf(unmatched));
            }
            if (file != null && JAH_COMMANDS.contains(file)) {
                return unknownCommandHint(file, unmatched);
            }
            if (command == null && file == null && unmatched.size() == 1) {
                return runFile(unmatched.get(0), List.of());
            }
            String extras = file == null ? String.join(" ", unmatched)
                    : (file + " " + String.join(" ", unmatched));
            err.println("rasta: unexpected arguments: " + extras);
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        if (command != null) {
            return runCommand(command);
        }
        if (file != null) {
            return runFile(file, List.of());
        }
        return runRepl();
    }

    private PrintWriter errWriter() {
        return new PrintWriter(err, true);
    }

    private int runFile(String name, List<String> scriptArgs) {
        Path path = cwd.resolve(name).normalize();
        if (Files.isRegularFile(path)) {
            try {
                String code = Files.readString(path, StandardCharsets.UTF_8);
                RastaRunner.runSource(code, path.toString(), out, err, scriptArgs);
                out.flush();
                return 0;
            } catch (RastaExit e) {
                out.flush();
                return e.code();
            } catch (PolyglotException e) {
                err.println(RastaErrors.format(e));
                return 1;
            } catch (IOException e) {
                err.println("rasta: " + e.getMessage());
                return 1;
            }
        }
        if (JAH_COMMANDS.contains(name)) {
            err.println("rasta: '" + name + "' is a jah command, not a rasta file");
            err.println("Try: jah " + name);
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        if ("eval".equals(name)) {
            err.println("rasta: source text is evaluated with -c/--command");
            err.println("Try: rasta -c '<code>'");
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        if (isCommandLike(name)) {
            err.println("rasta: unknown command '" + name + "'");
            err.println();
            spec.commandLine().usage(errWriter());
            return 2;
        }
        err.println("rasta: no such file: " + path);
        err.println("Run 'rasta help' for usage.");
        return 1;
    }

    private int unknownCommandHint(String name, List<String> args) {
        err.println("rasta: '" + name + "' is a jah command, not a rasta command");
        err.println("Try: jah " + name + " " + String.join(" ", args));
        err.println();
        spec.commandLine().usage(errWriter());
        return 2;
    }

    private static boolean isCommandLike(String name) {
        return !name.contains("/") && !name.contains("\\") && !name.endsWith(".rasta");
    }

    private int runCommand(String code) {
        try {
            RastaRunner.runSource(code, "<command>", out, err);
            out.flush();
            return 0;
        } catch (RastaExit e) {
            out.flush();
            return e.code();
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        }
    }

    private int runRepl() {
        if (!interactive) {
            return runPipedStdin();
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
                evalReplChunk(chunk, declarations);
            }
            if (buffer.length() > 0) {
                evalReplChunk(buffer.toString(), declarations);
            }
            out.println();
            out.flush();
            return 0;
        } catch (RastaExit e) {
            out.flush();
            return e.code();
        } catch (IOException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
    }

    private int runPipedStdin() {
        try {
            String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String result = RastaRunner.evalSourceForDisplay(code, "<stdin>", out, err);
            if (result != null) {
                out.println(result);
            }
            out.flush();
            return 0;
        } catch (RastaExit e) {
            out.flush();
            return e.code();
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        } catch (IOException e) {
            err.println("rasta: " + e.getMessage());
            return 1;
        }
    }

    private void evalReplChunk(String chunk, StringBuilder declarations) {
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

    static String versionLine() {
        return "rasta " + RastaVersion.get() + " / Rasta";
    }

    @Command(name = "version", description = "Show version information.")
    public static final class VersionCommand implements Callable<Integer> {

        @ParentCommand
        RastaCli parent;

        @Option(names = {"-h", "--help"}, usageHelp = true,
                description = "Show this help message and exit.")
        boolean helpRequested;

        @Override
        public Integer call() {
            parent.out.println(versionLine());
            return 0;
        }
    }

    public static final class VersionProvider implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            return new String[] {versionLine()};
        }
    }
}
