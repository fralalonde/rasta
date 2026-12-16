package rasta.jah.maven;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.maven.api.di.Named;
import org.apache.maven.api.di.Singleton;
import org.apache.maven.api.model.Dependency;
import org.apache.maven.api.model.Model;
import org.apache.maven.api.services.Source;
import org.apache.maven.api.services.Sources;
import org.apache.maven.api.spi.ModelParser;
import org.apache.maven.api.spi.ModelParserException;
import rasta.jah.JahProject;
import rasta.jah.kdl.KdlDocument;
import rasta.jah.kdl.KdlParser;

/**
 * Maven 4 ModelParser SPI for KDL Jahfile. This is the polyglot replacement:
 * Maven 4 talks KDL at the model edge, then does Maven things inside.
 */
@Named
@Singleton
public final class KdlModelParser implements ModelParser {

    @Override
    public Optional<Source> locate(Path dir) {
        Path manifest = JahProject.findManifest(dir);
        return manifest == null ? Optional.empty() : Optional.of(Sources.fromPath(manifest));
    }

    @Override
    public Model parse(Source source, Map<String, ?> options) throws ModelParserException {
        try {
            String text;
            try (InputStream in = source.openStream()) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            KdlDocument doc = KdlParser.parse(text, source.getLocation());
            Path manifest = source.getPath();
            Path dir = manifest == null ? null : manifest.getParent();
            JahProject p = JahProject.fromKdl(doc, dir);

            Map<String, String> props = new LinkedHashMap<>(p.properties());
            props.put("rasta.entry", p.entry());

            List<Dependency> deps = new ArrayList<>();
            for (JahProject.Dependency d : p.dependencies()) {
                Dependency.Builder b = Dependency.newBuilder()
                        .groupId(d.groupId())
                        .artifactId(d.artifactId());
                if (d.version() != null && !d.version().isBlank()) {
                    b.version(d.version());
                }
                if (d.scope() != null && !d.scope().isBlank()) {
                    b.scope(d.scope());
                }
                deps.add(b.build());
            }

            Model.Builder model = Model.newBuilder(true)
                    .modelVersion("4.0.0")
                    .modelEncoding("UTF-8")
                    .groupId(p.groupId())
                    .artifactId(p.artifactId())
                    .version(p.version())
                    .packaging(p.packaging())
                    .name(p.name())
                    .description(p.description())
                    .properties(props)
                    .dependencies(deps);
            if (manifest != null) {
                model.pomFile(manifest);
            }
            return model.build();
        } catch (IOException | RuntimeException e) {
            throw new ModelParserException(e.getMessage(), e);
        }
    }
}
