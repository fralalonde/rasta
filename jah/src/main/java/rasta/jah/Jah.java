package rasta.jah;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.apache.maven.cling.MavenCling;
import org.graalvm.polyglot.PolyglotException;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;
import rasta.jah.format.FormatterCli;
import rasta.jah.kdl.KdlException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaExit;
import rasta.lang.RastaModules;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lsp.RastaLspServer;

/**
 * jah — Rasta project and build tool. Runs the app. Maven 4 inside, KDL Jahfile
 * outside. No Gradle. Ever.
 */
@Command(
        name = "jah",
        description = "Rasta project and build tool: run, check, test, new, build, serve, debug, and release.",
        subcommands = {
                Jah.RunCommand.class,
                Jah.CheckCommand.class,
                Jah.TestCommand.class,
                Jah.NewCommand.class,
                Jah.BuildCommand.class,
                Jah.ServeCommand.class,
                Jah.DebugCommand.class,
                Jah.FormatCommand.class,
                Jah.ReleaseCommand.class,
                Jah.VersionCommand.class,
                CommandLine.HelpCommand.class
        },
        synopsisHeading = "Usage: ",
        descriptionHeading = "%n",
        optionListHeading = "%nOptions:%n",
        parameterListHeading = "%nParameters:%n",
        commandListHeading = "%nCommands:%n",
        footerHeading = "%nExamples:%n",
        footer = {
                "  jah new myapp",
                "  jah run myapp",
                "  jah check myapp",
                "  jah format .",
                "  jah test myapp",
                "  jah build validate",
                "  jah serve",
                "  jah release --help"
        },
        versionProvider = Jah.VersionProvider.class)
public final class Jah implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Option(names = {"-h", "--help"}, usageHelp = true,
            description = "Show this help message and exit.")
    boolean helpRequested;

    @Option(names = {"-v", "-V", "--version"}, versionHelp = true,
            description = "Print version information and exit.")
    boolean versionRequested;

    private final Path cwd;
    private final PrintStream out;
    private final PrintStream err;

    private Jah(Path cwd, PrintStream out, PrintStream err) {
        this.cwd = cwd;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        // Single fat jar: the shaded jar drops module-info, so class-path isolation
        // cannot sniff its modules. Use the plain class-path service loader instead.
        if (System.getProperty("polyglotimpl.DisableClassPathIsolation") == null) {
            System.setProperty("polyglotimpl.DisableClassPathIsolation", "true");
        }
        int code = run(args, System.out, System.err, Path.of("").toAbsolutePath());
        if (code != 0) {
            System.exit(code);
        }
    }

    /** Testable entry point. Returns process exit code. */
    public static int run(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Jah command = new Jah(cwd, out, err);
        CommandLine cli = new CommandLine(command);
        cli.setOut(new PrintWriter(out, true));
        cli.setErr(new PrintWriter(err, true));
        // Maven arguments and release commands pass through untouched.
        for (String name : List.of("build", "release")) {
            CommandLine sub = cli.getSubcommands().get(name);
            if (sub != null) {
                sub.setUnmatchedOptionsArePositionalParams(true);
            }
        }
        cli.setParameterExceptionHandler((ex, commandArgs) -> {
            CommandLine failing = ex.getCommandLine();
            PrintWriter error = failing.getErr();
            String message = ex.getMessage();
            if ("jah".equals(failing.getCommandSpec().name())
                    && message != null
                    && message.startsWith("Unmatched argument at index 0: ")) {
                message = "unknown command " + message.substring("Unmatched argument at index 0: ".length());
            }
            error.println("jah: " + message);
            error.println();
            failing.usage(error);
            error.println();
            error.println("Run 'jah help' for command details.");
            error.flush();
            return 2;
        });
        cli.setExecutionExceptionHandler((ex, commandLine, parseResult) -> {
            PrintWriter error = commandLine.getErr();
            error.println("jah: " + (ex.getMessage() == null ? ex : ex.getMessage()));
            error.flush();
            return 1;
        });
        return cli.execute(args);
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getOut());
        return 0;
    }

    static String versionLine() {
        return "jah " + RastaVersion.get() + " / Maven 4 inside / Rasta";
    }

    @Command(name = "run",
            description = "Run the app: a .rasta source file or a project directory (default: current project entry).",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class RunCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(index = "0", arity = "0..1", paramLabel = "TARGET",
                description = "Rasta source file or project directory (default: current Jahfile entry).")
        String target;

        @Override
        public Integer call() {
            return cmdRun(target, parent.out, parent.err, parent.cwd);
        }
    }

    @Command(name = "check",
            description = "Parse and type check the module graph without running it.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class CheckCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(index = "0", arity = "0..1", paramLabel = "TARGET",
                description = "Rasta source file or project directory (default: current Jahfile entry).")
        String target;

        @Override
        public Integer call() {
            return cmdCheck(target, parent.out, parent.err, parent.cwd);
        }
    }

    @Command(name = "test",
            description = "Run tests: tests/**/*.rasta, *_test.rasta, or an explicit test file or directory.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class TestCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(index = "0", arity = "0..1", paramLabel = "TARGET",
                description = "Test file, project directory, or directory to search (default: current directory).")
        String target;

        @Override
        public Integer call() {
            return cmdTest(target, parent.out, parent.err, parent.cwd);
        }
    }

    @Command(name = "new", aliases = {"init"},
            description = "Create a Rasta project with a KDL Jahfile, src/main.rasta, and .mvn/.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class NewCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(index = "0", arity = "1", paramLabel = "NAME",
                description = "Project directory name (letters, digits, _ and -).")
        String name;

        @Override
        public Integer call() {
            return cmdNew(name, parent.out, parent.err, parent.cwd);
        }
    }

    @Command(name = "build",
            description = "Run embedded Maven 4 on the KDL project model (default goal: package). Arguments pass through to Maven.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class BuildCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(arity = "0..*", paramLabel = "MAVEN_ARGS",
                description = "Maven goals, phases, and options (default: package).")
        List<String> mavenArgs = new ArrayList<>();

        @Override
        public Integer call() {
            return cmdBuild(mavenArgs, parent.out, parent.err);
        }
    }

    @Command(name = "serve",
            description = "Start the Rasta language server (rasta-lsp) on stdin/stdout.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n")
    public static final class ServeCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;

        @Override
        public Integer call() {
            return cmdServe(parent.err);
        }
    }

    @Command(name = "debug",
            description = "Start the Debug Adapter Protocol server on stdin/stdout.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class DebugCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
        boolean helpRequested;
        @Parameters(index = "0", arity = "0..1", paramLabel = "TARGET",
                description = "Rasta source file or project directory (default: current Jahfile entry if present).")
        String target;

        @Override
        public Integer call() {
            return cmdDebug(target, parent.out, parent.err, parent.cwd);
        }
    }

    @Command(name = "format",
            description = "Format Rasta sources using sane defaults, per-module config, or inline directives.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n", optionListHeading = "%nOptions:%n", parameterListHeading = "%nParameters:%n")
    public static final class FormatCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true,
                description = "Show this help message and exit.")
        boolean helpRequested;
        @Option(names = {"--check"},
                description = "Check formatting without writing; exit 1 when a file needs changes.")
        boolean check;
        @Option(names = {"--stdout", "--print"},
                description = "Print formatted source for one target to stdout instead of writing.")
        boolean stdout;
        @Option(names = {"--indent"}, paramLabel = "N",
                description = "Indent width in spaces (1..16).")
        Integer indent;
        @Option(names = {"--max-width"}, paramLabel = "N",
                description = "Soft line width before wrapping (20..1000).")
        Integer maxWidth;
        @Option(names = {"--config"}, paramLabel = "FILE",
                description = "Use this format config file instead of discovering .jahfmt.")
        Path configPath;
        @Option(names = {"--no-config"},
                description = "Ignore .jahfmt and Jahfile format configuration.")
        boolean noConfig;
        @Parameters(index = "0", arity = "0..*", paramLabel = "TARGET",
                description = "Files or directories to format (default: current directory).")
        List<String> targets = new ArrayList<>();

        @Override
        public Integer call() {
            if (check && stdout) {
                parent.err.println("jah: --check and --stdout cannot be combined");
                return 2;
            }
            return FormatterCli.run(targets,
                    new FormatterCli.Options(check, stdout, indent, maxWidth,
                            configPath, noConfig),
                    parent.cwd, parent.out, parent.err);
        }
    }

    @Command(name = "release",
            description = "Prepare and publish semantic releases. Pass --help after release for release commands and options.",
            synopsisHeading = "Usage: ", descriptionHeading = "%n")
    public static final class ReleaseCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Parameters(arity = "0..*", paramLabel = "COMMAND ...",
                description = "Release command and options (see: jah release --help).")
        List<String> releaseArgs = new ArrayList<>();

        @Override
        public Integer call() {
            return ReleaseCli.run(releaseArgs.toArray(new String[0]), parent.cwd,
                    System.getenv(), System.in, parent.out, parent.err);
        }
    }

    @Command(name = "version", description = "Show version information.")
    public static final class VersionCommand implements Callable<Integer> {
        @ParentCommand
        Jah parent;
        @Option(names = {"-h", "--help"}, usageHelp = true, description = "Show this help message and exit.")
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

    private static int cmdRun(String target, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(target, cwd);
        } catch (IOException | KdlException | IllegalArgumentException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
        if (file == null) {
            err.println("jah: no target. Give a .rasta file or a dir with a Jahfile.");
            return 1;
        }
        if (!Files.isRegularFile(file)) {
            err.println("jah: no such file: " + file);
            return 1;
        }
        try {
            String code = Files.readString(file, StandardCharsets.UTF_8);
            RastaRunner.runSource(code, file.toString(), out, err);
            out.flush();
            return 0;
        } catch (RastaExit e) {
            out.flush();
            return e.code();
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        } catch (IOException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdCheck(String target, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(target, cwd);
        } catch (IOException | KdlException | IllegalArgumentException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
        if (file == null || !Files.isRegularFile(file)) {
            err.println("jah: no such file to check");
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
            err.println("jah: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdTest(String targetArg, PrintStream out, PrintStream err, Path cwd) {
        Path target = targetArg != null ? cwd.resolve(targetArg).normalize() : cwd;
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
                err.println("jah: " + e.getMessage());
                return 1;
            }
        } else {
            err.println("jah: no such file: " + target);
            return 1;
        }
        if (tests.isEmpty()) {
            err.println("jah: no tests found");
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
                err.println("jah: " + e.getMessage());
                failed++;
            }
        }
        if (failed > 0) {
            err.println("jah: " + failed + " of " + tests.size() + " tests failed");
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

    /** Resolve target: explicit .rasta file, explicit dir/Jahfile, or cwd/Jahfile. */
    private static Path resolveEntry(String target, Path cwd) throws IOException, KdlException {
        Path path = target != null ? cwd.resolve(target).normalize() : cwd;
        if (Files.isDirectory(path)) {
            JahProject project = JahProject.load(path);
            return path.resolve(project.entry()).normalize();
        }
        return path;
    }

    private static int cmdNew(String name, PrintStream out, PrintStream err, Path cwd) {
        if (name == null) {
            err.println("jah: new wants a name");
            return 2;
        }
        if (!name.matches("[A-Za-z][A-Za-z0-9_-]*")) {
            err.println("jah: bad name '" + name + "'. Letters, digits, _ and - only.");
            return 2;
        }
        Path dir = cwd.resolve(name);
        if (Files.exists(dir)) {
            err.println("jah: " + name + " already exist");
            return 1;
        }
        try {
            Files.createDirectories(dir.resolve("src"));
            // Maven 4 uses .mvn/ as the project-root marker. Empty is enough.
            Files.createDirectories(dir.resolve(".mvn"));
            Files.writeString(dir.resolve("Jahfile"), """
                    // %s — Jahfile (KDL). Versionless until a git tag says otherwise.
                    project {
                        name "%s"
                        group-id "org.rasta"
                        artifact-id "%s"
                        entry "src/main.rasta"
                    }
                    """.formatted(name, name, name), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("src").resolve("main.rasta"), """
                    // %s — made by jah.
                    fn main() {
                        print("One love from %s");
                    }
                    """.formatted(name, name), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("README.md"),
                    "# " + name + "\n\nRasta project. Built with `jah`.\n", StandardCharsets.UTF_8);
            out.println("jah: made " + name + " (run: jah run " + name + ")");
            return 0;
        } catch (IOException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdBuild(List<String> userArgs, PrintStream out, PrintStream err) {
        List<String> mavenArgs = new ArrayList<>();
        mavenArgs.add("-B");
        if (!userArgs.isEmpty()) {
            mavenArgs.addAll(userArgs);
        } else {
            mavenArgs.add("package");
        }
        try {
            if (System.getProperty("maven.home") == null) {
                System.setProperty("maven.home", prepareMavenHome().toString());
            }
            // Maven 4's new-gen CLI, embedded. Same engine, no shelling out to mvn.
            return new MavenCling().run(mavenArgs.toArray(new String[0]), System.in, out, err, true);
        } catch (IOException | RuntimeException e) {
            err.println("jah: Maven 4 wobbled: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdServe(PrintStream err) {
        try {
            RastaLspServer.run(System.in, System.out, err);
            return 0;
        } catch (IOException e) {
            err.println("jah: serve: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdDebug(String target, PrintStream out, PrintStream err, Path cwd) {
        Path resolved = null;
        try {
            if (target != null) {
                resolved = resolveEntry(target, cwd);
            } else if (JahProject.findManifest(cwd) != null) {
                resolved = resolveEntry(null, cwd);
            }
        } catch (IOException | KdlException | IllegalArgumentException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
        try {
            return DapServer.run(System.in, System.out, err, cwd, resolved);
        } catch (IOException e) {
            err.println("jah: debug: " + e.getMessage());
            return 1;
        }
    }

    /** Maven 4 wants a maven.home with conf/maven-system.properties. Give it one. */
    private static synchronized Path prepareMavenHome() throws IOException {
        if (preparedMavenHome != null) {
            return preparedMavenHome;
        }
        Path home = Files.createTempDirectory("jah-maven-home-");
        Path conf = home.resolve("conf");
        Files.createDirectories(conf);
        try (InputStream in = Jah.class.getResourceAsStream("/rasta/jah/maven-system.properties")) {
            if (in == null) {
                throw new IOException("missing bundled maven-system.properties");
            }
            Files.copy(in, conf.resolve("maven-system.properties"));
        }
        home.toFile().deleteOnExit();
        preparedMavenHome = home;
        return home;
    }

    private static Path preparedMavenHome;
}
