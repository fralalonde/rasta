package rasta.jah.format;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import rasta.jah.kdl.KdlDocument;
import rasta.jah.kdl.KdlException;
import rasta.jah.kdl.KdlNode;
import rasta.jah.kdl.KdlParser;
import rasta.lang.parser.RastaSyntaxException;

/** File discovery, config loading, and reporting for {@code jah format}. */
public final class FormatterCli {

    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", ".mvn", ".idea", ".vscode", "target", "build", "dist",
            "node_modules", "__pycache__");

    private FormatterCli() {
    }

    public record Options(boolean check, boolean stdout, Integer indent, Integer maxWidth,
            Path configPath, boolean ignoreConfig) {
    }

    public static int run(List<String> rawTargets, Options options, Path cwd,
            PrintStream out, PrintStream err) {
        List<Path> files = new ArrayList<>();
        try {
            files.addAll(resolveTargets(rawTargets, cwd));
        } catch (IOException e) {
            err.println("jah: " + e.getMessage());
            return 1;
        }
        if (files.isEmpty()) {
            err.println("jah: no .rasta files found");
            return 1;
        }
        if (options.stdout() && files.size() != 1) {
            err.println("jah: --stdout wants one target");
            return 2;
        }

        boolean changed = false;
        for (Path file : files) {
            try {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                FormatConfig config = configFor(file, cwd, options);
                String formatted = RastaFormatter.format(source, label(cwd, file), config);
                if (options.stdout()) {
                    out.print(formatted);
                    out.flush();
                    continue;
                }
                if (formatted.equals(source)) {
                    continue;
                }
                changed = true;
                if (options.check()) {
                    err.println("jah format: " + label(cwd, file) + " needs formatting");
                    continue;
                }
                Files.writeString(file, formatted, StandardCharsets.UTF_8);
            } catch (RastaSyntaxException e) {
                err.println("error: " + e.getMessage());
                return 1;
            } catch (IOException | IllegalArgumentException e) {
                err.println("jah: " + e.getMessage());
                return 1;
            }
        }
        if (options.check() && changed) {
            return 1;
        }
        return 0;
    }

    private static List<Path> resolveTargets(List<String> rawTargets, Path cwd)
            throws IOException {
        List<Path> roots = new ArrayList<>();
        if (rawTargets == null || rawTargets.isEmpty()) {
            roots.add(cwd);
        } else {
            for (String target : rawTargets) {
                Path resolved = cwd.resolve(target).normalize();
                if (!Files.exists(resolved)) {
                    throw new IOException("no such file or directory: " + target);
                }
                roots.add(resolved);
            }
        }
        List<Path> files = new ArrayList<>();
        for (Path root : roots) {
            if (Files.isRegularFile(root)) {
                if (root.getFileName().toString().endsWith(".rasta")) {
                    files.add(root);
                }
                continue;
            }
            try (Stream<Path> stream = Files.walk(root)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".rasta"))
                        .filter(path -> !insideSkippedDirectory(root, path))
                        .forEach(files::add);
            }
        }
        files.sort(Comparator.comparing(Path::toString));
        return files;
    }

    private static boolean insideSkippedDirectory(Path root, Path file) {
        Path relative = root.relativize(file);
        for (int i = 0; i < relative.getNameCount() - 1; i++) {
            if (SKIP_DIRS.contains(relative.getName(i).toString())) {
                return true;
            }
        }
        return false;
    }

    private static FormatConfig configFor(Path file, Path cwd, Options options)
            throws IOException {
        FormatConfig config = new FormatConfig();
        if (options.configPath() != null) {
            Path explicit = cwd.resolve(options.configPath()).normalize();
            if (!Files.isRegularFile(explicit)) {
                throw new IOException("no format config: " + options.configPath());
            }
            applyConfigFile(explicit, config);
        } else if (!options.ignoreConfig()) {
            applyDiscoveredConfig(file, cwd, config);
        }
        if (options.indent() != null) {
            config.set("indent", Integer.toString(options.indent()));
        }
        if (options.maxWidth() != null) {
            config.set("max-width", Integer.toString(options.maxWidth()));
        }
        return config;
    }

    private static void applyDiscoveredConfig(Path file, Path cwd, FormatConfig config)
            throws IOException {
        Path directory = file.toAbsolutePath().normalize().getParent();
        Path stop = cwd.toAbsolutePath().normalize();
        Path candidate = null;
        for (Path current = directory; current != null; current = current.getParent()) {
            for (String name : List.of(".jahfmt", ".jahfmt.kdl", "jahfmt.kdl")) {
                Path path = current.resolve(name);
                if (Files.isRegularFile(path)) {
                    candidate = path;
                    break;
                }
            }
            if (candidate != null || current.equals(stop) || current.getParent() == null) {
                break;
            }
        }
        if (candidate != null) {
            applyConfigFile(candidate, config);
            return;
        }
        for (Path current = directory; current != null; current = current.getParent()) {
            for (String name : List.of("Jahfile", "Jahfile.kdl")) {
                Path manifest = current.resolve(name);
                if (Files.isRegularFile(manifest)) {
                    applyJahfileFormat(manifest, config);
                    return;
                }
            }
            if (current.equals(stop) || current.getParent() == null) {
                break;
            }
        }
    }

    private static void applyJahfileFormat(Path manifest, FormatConfig config)
            throws IOException {
        KdlDocument doc = parseKdl(manifest);
        KdlNode format = doc.first("format");
        if (format != null) {
            applyNodes(format.children, config, manifest.toString());
            applyProperties(format, config, manifest.toString());
            if (!format.children.isEmpty() || !format.properties.isEmpty()) {
                return;
            }
            if (!format.args.isEmpty()) {
                throw new IllegalArgumentException(
                        manifest + ": format block wants options");
            }
        }
    }

    private static void applyConfigFile(Path path, FormatConfig config) throws IOException {
        KdlDocument doc = parseKdl(path);
        List<KdlNode> nodes = new ArrayList<>();
        KdlNode formatBlock = doc.first("format");
        if (formatBlock != null) {
            if (!formatBlock.children.isEmpty() || !formatBlock.properties.isEmpty()) {
                applyNodes(formatBlock.children, config, path.toString());
                applyProperties(formatBlock, config, path.toString());
                return;
            }
            if (!formatBlock.args.isEmpty()) {
                throw new IllegalArgumentException(
                        path + ": format block wants child options");
            }
        }
        nodes.addAll(doc.nodes());
        applyNodes(nodes, config, path.toString());
    }

    private static KdlDocument parseKdl(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        try {
            return KdlParser.parse(text, path.toString());
        } catch (KdlException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private static void applyNodes(List<KdlNode> nodes, FormatConfig config,
            String sourceName) {
        for (KdlNode node : nodes) {
            if (node.name.equals("format")) {
                applyNodes(node.children, config, sourceName);
                applyProperties(node, config, sourceName);
                continue;
            }
            if (!node.properties.isEmpty()) {
                applyProperties(node, config, sourceName);
                if (node.args.isEmpty()) {
                    continue;
                }
            }
            if (node.args.isEmpty()) {
                throw new IllegalArgumentException(
                        sourceName + ":" + node.line + ":" + node.col
                                + ": format option " + node.name + " wants a value");
            }
            applyOption(config, node.name, String.valueOf(node.args.get(0)), sourceName);
        }
    }

    private static void applyProperties(KdlNode node, FormatConfig config,
            String sourceName) {
        for (var entry : node.properties.entrySet()) {
            applyOption(config, entry.getKey(), String.valueOf(entry.getValue()), sourceName);
        }
    }

    private static void applyOption(FormatConfig config, String key, String value,
            String sourceName) {
        try {
            config.set(key, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    sourceName + ": " + e.getMessage(), e);
        }
    }

    private static String label(Path cwd, Path file) {
        Path base = cwd.toAbsolutePath().normalize();
        Path absolute = file.toAbsolutePath().normalize();
        if (absolute.startsWith(base)) {
            return base.relativize(absolute).toString().replace('\\', '/');
        }
        return file.toString();
    }
}
