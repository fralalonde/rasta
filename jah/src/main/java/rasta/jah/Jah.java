package rasta.jah;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.maven.cling.MavenCling;
import org.graalvm.polyglot.PolyglotException;
import rasta.jah.kdl.KdlException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaModules;
import rasta.lang.RastaRunner;
import rasta.lang.RastaVersion;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lsp.RastaLspServer;

/**
 * jah — Rasta build tool. Runs the app. Maven 4 inside, KDL Jahfile outside.
 * No Gradle. Ever.
 */
public final class Jah {

    private Jah() {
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
        return run(args, out, err, cwd, System.getenv());
    }

    /** Testable entry point with an explicit environment for build integrations. */
    public static int run(String[] args, PrintStream out, PrintStream err, Path cwd,
            Map<String, String> env) {
        if (args.length == 0 || "help".equals(args[0]) || "-h".equals(args[0]) || "--help".equals(args[0])) {
            printUsage(out);
            return 0;
        }
        return switch (args[0]) {
            case "version", "--version", "-v" -> {
                out.println("jah " + version() + " / Maven 4 inside / Rasta");
                yield 0;
            }
            case "run" -> cmdRun(args, out, err, cwd);
            case "check" -> cmdCheck(args, out, err, cwd);
            case "test" -> cmdTest(args, out, err, cwd);
            case "new", "init" -> cmdNew(args, out, err, cwd);
            case "build" -> cmdBuild(args, out, err, cwd, env);
            case "serve" -> cmdServe(err);
            case "debug" -> cmdDebug(args, out, err, cwd);
            case "release" -> ReleaseCli.run(java.util.Arrays.copyOfRange(args, 1, args.length),
                    cwd, System.getenv(), System.in, out, err);
            default -> {
                err.println("jah: don't know '" + args[0] + "'. Try: jah help");
                yield 2;
            }
        };
    }

    private static String version() {
        return RastaVersion.get();
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                jah — Rasta build tool (Maven 4 inside, KDL Jahfile outside)

                usage:
                  jah run [file.rasta | dir]   run the app (no args: Jahfile entry)
                  jah check [file.rasta | dir] parse and type check. No run.
                  jah test [file.rasta | dir]  run tests (tests/**/*.rasta or *_test.rasta)
                  jah new <name>               make a Rasta project with KDL Jahfile
                  jah build [maven args...]    embedded Maven 4 on the KDL model
                  jah serve                    LSP server on stdin/stdout
                  jah debug [file.rasta | dir] DAP debugger on stdin/stdout
                  jah release <command>        semantic releases (version, list, major/minor/patch, ci)
                  jah version                  show version
                  jah help                     this

                No Gradle. No XML Jahfile. Version comes from git: short commit or v-tag.""");
    }

    private static int cmdRun(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(args, cwd);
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
        } catch (PolyglotException e) {
            err.println(RastaErrors.format(e));
            return 1;
        } catch (IOException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
    }

    private static int cmdCheck(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path file;
        try {
            file = resolveEntry(args, cwd);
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

    private static int cmdTest(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path target = args.length >= 2 ? cwd.resolve(args[1]).normalize() : cwd;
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
    private static Path resolveEntry(String[] args, Path cwd) throws IOException {
        Path target = args.length >= 2 ? cwd.resolve(args[1]).normalize() : cwd;
        if (Files.isDirectory(target)) {
            JahProject project = JahProject.load(target);
            return target.resolve(project.entry()).normalize();
        }
        return target;
    }

    private static int cmdNew(String[] args, PrintStream out, PrintStream err, Path cwd) {
        if (args.length < 2) {
            err.println("jah: new wants a name");
            return 2;
        }
        String name = args[1];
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

    private static int cmdBuild(String[] args, PrintStream out, PrintStream err, Path cwd,
            Map<String, String> env) {
        if (!buildRustFfi(cwd, env, out, err)) {
            return 1;
        }
        List<String> mavenArgs = new ArrayList<>();
        mavenArgs.add("-B");
        if (args.length >= 2) {
            for (int i = 1; i < args.length; i++) {
                mavenArgs.add(args[i]);
            }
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

    /** Builds every Rust cdylib listed under native { rust "..." } in the Jahfile. */
    static boolean buildRustFfi(Path dir, Map<String, String> env, PrintStream out, PrintStream err) {
        if (JahProject.findManifest(dir) == null) {
            return true;
        }
        JahProject project;
        try {
            project = JahProject.load(dir);
        } catch (IOException | RuntimeException e) {
            err.println("jah: " + e.getMessage());
            return false;
        }
        if (project.rustFfi().isEmpty()) {
            return true;
        }
        String cargo = env.getOrDefault("CARGO", "cargo");
        for (String relative : project.rustFfi()) {
            Path crateDir = dir.resolve(relative).normalize();
            Path manifest = crateDir.resolve("Cargo.toml");
            if (!Files.isRegularFile(manifest)) {
                err.println("jah: rust crate not found: " + crateDir);
                return false;
            }
            out.println("jah: cargo build --release " + relative);
            ProcessBuilder builder = new ProcessBuilder(
                    cargo, "build", "--release", "--manifest-path", manifest.toString());
            builder.directory(crateDir.toFile());
            builder.redirectErrorStream(true);
            Map<String, String> childEnv = builder.environment();
            childEnv.putAll(env);
            try {
                Process process = builder.start();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        out.println(line);
                    }
                }
                int status = process.waitFor();
                if (status != 0) {
                    err.println("jah: cargo build failed for " + relative + " (exit " + status + ")");
                    return false;
                }
            } catch (IOException e) {
                err.println("jah: cannot run cargo for " + relative + ": " + e.getMessage());
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                err.println("jah: cargo build interrupted for " + relative);
                return false;
            }
        }
        return true;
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

    private static int cmdDebug(String[] args, PrintStream out, PrintStream err, Path cwd) {
        Path target = null;
        try {
            if (args.length >= 2) {
                target = resolveEntry(args, cwd);
            } else if (JahProject.findManifest(cwd) != null) {
                target = resolveEntry(new String[] {"debug"}, cwd);
            }
        } catch (IOException | KdlException | IllegalArgumentException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
        try {
            return DapServer.run(System.in, System.out, err, cwd, target);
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
