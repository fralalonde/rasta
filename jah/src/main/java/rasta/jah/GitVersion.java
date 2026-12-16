package rasta.jah;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Versionless until released. Tag vX.Y.Z wins; else short commit id; dirty adds
 * -SNAPSHOT. No git or no commit = 0.0.0-SNAPSHOT. Same rule as the Maven extension.
 */
final class GitVersion {

    private GitVersion() {
    }

    static String resolve(Path dir) {
        if (dir == null) {
            return "0.0.0-SNAPSHOT";
        }
        try {
            String tag = run(dir, "git", "describe", "--tags", "--exact-match", "--match", "v*", "HEAD");
            if (tag.startsWith("v") && tag.length() > 1) {
                return tag.substring(1);
            }
            String commit = run(dir, "git", "rev-parse", "--short", "HEAD");
            if (commit.isEmpty()) {
                return "0.0.0-SNAPSHOT";
            }
            String status = run(dir, "git", "status", "--porcelain");
            return commit + (status.isEmpty() ? "" : "-SNAPSHOT");
        } catch (IOException | InterruptedException | RuntimeException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return "0.0.0-SNAPSHOT";
        }
    }

    private static String run(Path dir, String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command)
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .start();
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return "";
        }
        if (process.exitValue() != 0) {
            return "";
        }
        return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    }
}
