package rasta.lang;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import rasta.lang.modules.ModuleGraph;
import rasta.lang.types.TypeChecker;

/** Shared front-end entry for checking file-based module graphs. */
public final class RastaModules {

    private RastaModules() {
    }

    public static ModuleGraph loadFile(Path file) throws IOException {
        Path normalized = file.toAbsolutePath().normalize();
        String text = Files.readString(normalized, StandardCharsets.UTF_8);
        return ModuleGraph.load(normalized.toString(), text, normalized.getParent());
    }

    public static ModuleGraph loadSource(String sourceName, String text) throws IOException {
        return ModuleGraph.load(sourceName, text);
    }

    public static void checkFile(Path file) throws IOException {
        TypeChecker.checkModules(loadFile(file));
    }

    public static void checkSource(String sourceName, String text) throws IOException {
        TypeChecker.checkModules(ModuleGraph.load(sourceName, text));
    }
}
