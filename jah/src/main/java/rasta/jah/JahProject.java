package rasta.jah;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.jah.kdl.KdlDocument;
import rasta.jah.kdl.KdlNode;
import rasta.jah.kdl.KdlParser;

/** Project view of a KDL Jahfile. Used by jah run and by the Maven 4 ModelParser. */
public record JahProject(
        String name,
        String groupId,
        String artifactId,
        String version,
        String packaging,
        String entry,
        String description,
        List<Dependency> dependencies,
        Map<String, String> properties,
        List<String> rustFfi) {

    public record Dependency(String groupId, String artifactId, String version, String scope) {
    }

    public static Path findManifest(Path dir) {
        if (dir == null) {
            return null;
        }
        for (String name : List.of("Jahfile", "Jahfile.kdl")) {
            Path f = dir.resolve(name);
            if (Files.isRegularFile(f)) {
                return f;
            }
        }
        return null;
    }

    public static JahProject load(Path dir) throws IOException {
        Path manifest = findManifest(dir);
        if (manifest == null) {
            throw new IOException("no Jahfile in " + dir);
        }
        String text = Files.readString(manifest, StandardCharsets.UTF_8);
        KdlDocument doc = KdlParser.parse(text, manifest.toString());
        return fromKdl(doc, dir);
    }

    public static JahProject fromKdl(KdlDocument doc, Path dir) {
        KdlNode project = doc.first("project");
        if (project == null) {
            throw new IllegalArgumentException("Jahfile wants project { ... }");
        }
        String dirName = dir == null || dir.getFileName() == null ? "app" : dir.getFileName().toString();
        String name = project.childString("name", dirName);
        String artifactId = project.childString("artifact-id", name);
        String groupId = project.childString("group-id", "org.rasta");
        String version = project.childString("version", GitVersion.resolve(dir));
        String packaging = project.childString("packaging", "jar");
        String entry = project.childString("entry", "src/main.rasta");
        String description = project.childString("description", "");

        List<Dependency> dependencies = new ArrayList<>();
        for (KdlNode deps : project.childrenNamed("dependencies")) {
            for (KdlNode dep : deps.childrenNamed("dependency")) {
                String spec = dep.argString(0, "");
                String[] parts = spec.split(":");
                String g = parts.length > 0 ? parts[0] : "";
                String a = parts.length > 1 ? parts[1] : "";
                String v = parts.length > 2 ? parts[2] : dep.propertyString("version", null);
                String scope = dep.propertyString("scope", dep.argString(1, "compile"));
                if (!g.isEmpty() && !a.isEmpty()) {
                    dependencies.add(new Dependency(g, a, v, scope));
                }
            }
        }

        Map<String, String> properties = new LinkedHashMap<>();
        for (KdlNode props : project.childrenNamed("properties")) {
            for (KdlNode prop : props.children) {
                properties.put(prop.name, prop.argString(0, ""));
            }
        }
        List<String> rustFfi = new ArrayList<>();
        for (KdlNode nativeNode : project.childrenNamed("native")) {
            for (KdlNode rust : nativeNode.childrenNamed("rust")) {
                String path = rust.argString(0, "");
                if (!path.isBlank() && !rustFfi.contains(path)) {
                    rustFfi.add(path);
                }
            }
        }
        for (String nodeName : List.of("rust", "rust-ffi")) {
            for (KdlNode rust : project.childrenNamed(nodeName)) {
                String path = rust.argString(0, "");
                if (!path.isBlank() && !rustFfi.contains(path)) {
                    rustFfi.add(path);
                }
            }
        }
        return new JahProject(name, groupId, artifactId, version, packaging,
                entry, description, List.copyOf(dependencies), Map.copyOf(properties),
                List.copyOf(rustFfi));
    }
}
