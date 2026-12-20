package rasta.jah;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rasta.jah.kdl.KdlDocument;
import rasta.jah.kdl.KdlParser;

class JahProjectTest {

    @TempDir
    Path dir;

    @Test
    void mapsKdlToProjectWithDefaults() {
        KdlDocument doc = KdlParser.parse("""
                project {
                    name "myapp"
                    entry "src/main.rasta"
                    dependencies {
                        dependency "org.example:lib:1.2.3"
                        dependency "org.example:tools" version="4.5.6" scope="test"
                    }
                    properties {
                        flavor "ital"
                    }
                    native {
                        rust "native/counter"
                    }
                    rust-ffi "native/text"
                }
                """);
        JahProject p = JahProject.fromKdl(doc, dir);
        assertEquals("myapp", p.name());
        assertEquals("myapp", p.artifactId());
        assertEquals("org.rasta", p.groupId());
        assertEquals("0.0.0-SNAPSHOT", p.version());
        assertEquals("jar", p.packaging());
        assertEquals("src/main.rasta", p.entry());
        assertEquals("ital", p.properties().get("flavor"));
        assertEquals(List.of(
                new JahProject.Dependency("org.example", "lib", "1.2.3", "compile"),
                new JahProject.Dependency("org.example", "tools", "4.5.6", "test")), p.dependencies());
        assertEquals(List.of("native/counter", "native/text"), p.rustFfi());
    }

    @Test
    void loadFindsJahfileAndFallbacks() throws Exception {
        Files.writeString(dir.resolve("Jahfile"), """
                project {
                    name "blunt"
                    entry "main.rasta"
                }
                """);
        assertEquals(dir.resolve("Jahfile"), JahProject.findManifest(dir));
        JahProject p = JahProject.load(dir);
        assertEquals("blunt", p.name());
        assertEquals("main.rasta", p.entry());
        assertNull(JahProject.findManifest(dir.resolve("nope")));
    }

    @Test
    void defaultsArtifactIdToDirectoryName() throws Exception {
        Path app = dir.resolve("cool-app");
        Files.createDirectories(app);
        Files.writeString(app.resolve("Jahfile.kdl"), "project {\n}\n");
        JahProject p = JahProject.load(app);
        assertEquals("cool-app", p.artifactId());
        assertEquals("src/main.rasta", p.entry());
        assertTrue(p.dependencies().isEmpty());
    }
}
