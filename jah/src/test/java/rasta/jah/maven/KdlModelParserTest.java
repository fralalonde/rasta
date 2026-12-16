package rasta.jah.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.apache.maven.api.model.Model;
import org.apache.maven.api.services.Source;
import org.apache.maven.api.services.Sources;
import org.apache.maven.api.spi.ModelParserException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KdlModelParserTest {

    @TempDir
    Path dir;

    @Test
    void locatesAndParsesJahfileIntoMavenModel() throws Exception {
        Path jahfile = dir.resolve("Jahfile");
        Files.writeString(jahfile, """
                project {
                    name "myapp"
                    group-id "org.rasta.demo"
                    artifact-id "myapp"
                    entry "src/main.rasta"
                    properties {
                        flavor "ital"
                    }
                    dependencies {
                        dependency "org.example:lib:1.2.3"
                    }
                }
                """);
        KdlModelParser parser = new KdlModelParser();
        Optional<Source> located = parser.locate(dir);
        assertTrue(located.isPresent());
        assertEquals(jahfile, located.get().getPath());

        Model model = parser.parse(located.get(), Map.of());
        assertEquals("4.0.0", model.getModelVersion());
        assertEquals("org.rasta.demo", model.getGroupId());
        assertEquals("myapp", model.getArtifactId());
        assertEquals("0.0.0-SNAPSHOT", model.getVersion());
        assertEquals("jar", model.getPackaging());
        assertEquals("src/main.rasta", model.getProperties().get("rasta.entry"));
        assertEquals("ital", model.getProperties().get("flavor"));
        assertEquals(1, model.getDependencies().size());
        assertEquals("org.example", model.getDependencies().get(0).getGroupId());
        assertEquals("lib", model.getDependencies().get(0).getArtifactId());
        assertEquals("1.2.3", model.getDependencies().get(0).getVersion());
    }

    @Test
    void noJahfileMeansNoSource() {
        assertTrue(new KdlModelParser().locate(dir).isEmpty());
    }

    @Test
    void badKdlBecomesModelParserException() throws Exception {
        Path jahfile = dir.resolve("Jahfile");
        Files.writeString(jahfile, "project {\n  name \"oops\n}\n");
        KdlModelParser parser = new KdlModelParser();
        Source source = Sources.fromPath(jahfile);
        ModelParserException e = assertThrows(ModelParserException.class,
                () -> parser.parse(source, Map.of()));
        assertTrue(e.getMessage().contains("unclosed string"), e.getMessage());
    }
}
