package rasta.intellij;

import com.intellij.openapi.project.Project;
import java.nio.file.Files;
import java.nio.file.Path;

final class RastaCommands {
    private RastaCommands() {
    }

    static String workDir(Project project) {
        String base = project == null ? null : project.getBasePath();
        return base == null || base.isBlank() ? System.getProperty("user.dir") : base;
    }

    static String resolve(Project project, String configured) {
        String command = configured == null || configured.isBlank() ? "jah" : configured.trim();
        Path path = Path.of(command);
        if (path.isAbsolute()) {
            return command;
        }
        Path base = Path.of(workDir(project));
        if (command.contains("/") || command.contains("\\")) {
            return base.resolve(command).normalize().toString();
        }
        if ("jah".equals(command)) {
            Path local = base.resolve("bin").resolve("jah");
            if (Files.isRegularFile(local)) {
                return local.toAbsolutePath().toString();
            }
        }
        return command;
    }
}
