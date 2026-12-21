package rasta.lang;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** ProcessBuilder-backed command builder: argv, cwd, env, input, timeout, spawn/status/output. */
public final class RastaCommand implements RastaHostObject {

    private final String program;
    private final List<String> arguments = new ArrayList<>();
    private final Map<String, String> environment = new LinkedHashMap<>();
    private final List<String> removedEnvironment = new ArrayList<>();
    private Path cwd;
    private boolean clearEnv = false;
    private RastaBytes input;
    private long timeoutMillis = 0;

    public RastaCommand(String program) {
        this.program = program;
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "arg" -> RastaHost.method("arg", 1, args -> {
                arguments.add(RastaHost.text(args, 0, "arg"));
                return this;
            });
            case "cwd" -> RastaHost.method("cwd", 1, args -> {
                cwd = RastaHost.path(args, 0, "cwd").raw();
                return this;
            });
            case "env" -> RastaHost.method("env", 2, args -> {
                String key = RastaHost.text(args, 0, "env");
                String value = RastaHost.text(args, 1, "env");
                environment.put(key, value);
                removedEnvironment.remove(key);
                return this;
            });
            case "envRemove" -> RastaHost.method("envRemove", 1, args -> {
                String key = RastaHost.text(args, 0, "envRemove");
                environment.remove(key);
                removedEnvironment.add(key);
                return this;
            });
            case "clearEnv" -> RastaHost.method("clearEnv", 0, args -> {
                clearEnv = true;
                environment.clear();
                removedEnvironment.clear();
                return this;
            });
            case "input" -> RastaHost.method("input", 1, args -> {
                input = RastaHost.bytes(args, 0, "input");
                return this;
            });
            case "timeout" -> RastaHost.method("timeout", 1, args -> {
                long millis = RastaHost.integer(args, 0, "timeout");
                if (millis < 0) {
                    throw new RastaPanic("Command.timeout wants non-negative millis, got " + millis);
                }
                timeoutMillis = millis;
                return this;
            });
            case "status" -> RastaHost.method("status", 0, args -> status());
            case "output" -> RastaHost.method("output", 0, args -> output());
            case "spawn" -> RastaHost.method("spawn", 0, args -> spawn());
            default -> null;
        };
    }

    private ProcessBuilder builder() {
        List<String> command = new ArrayList<>();
        String executable = program;
        if (isWindows() && (program.endsWith(".cmd") || program.endsWith(".bat")
                || program.endsWith(".CMD") || program.endsWith(".BAT"))) {
            command.add("cmd");
            command.add("/c");
        }
        command.add(executable);
        command.addAll(arguments);
        ProcessBuilder builder = new ProcessBuilder(command);
        if (cwd != null) {
            builder.directory(cwd.toFile());
        }
        Map<String, String> env = builder.environment();
        if (clearEnv) {
            env.clear();
        }
        for (String key : removedEnvironment) {
            if (isWindows()) {
                env.keySet().removeIf(existing -> existing.equalsIgnoreCase(key));
            } else {
                env.remove(key);
            }
        }
        for (Map.Entry<String, String> entry : environment.entrySet()) {
            if (isWindows()) {
                env.keySet().removeIf(existing -> existing.equalsIgnoreCase(entry.getKey()));
            }
            env.put(entry.getKey(), entry.getValue());
        }
        return builder;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private Object status() {
        ProcessBuilder pb = builder();
        pb.inheritIO();
        try {
            Process process = pb.start();
            boolean finished = timeoutMillis <= 0
                    ? waitForever(process)
                    : process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor();
                return RastaHost.ioError("process timed out after " + timeoutMillis + " ms: "
                        + describe());
            }
            return (long) process.exitValue();
        } catch (IOException e) {
            return RastaHost.ioError(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RastaHost.ioError(e);
        }
    }

    private static boolean waitForever(Process process) throws InterruptedException {
        process.waitFor();
        return true;
    }

    private Object output() {
        ProcessBuilder pb = builder();
        ByteArrayOutputStream[] buffers = {new ByteArrayOutputStream(), new ByteArrayOutputStream()};
        AtomicReference<IOException> failure = new AtomicReference<>();
        try {
            Process process = pb.start();
            Thread outReader = Thread.ofVirtual().start(
                    () -> readAsync(process.getInputStream(), buffers[0], failure));
            Thread errReader = Thread.ofVirtual().start(
                    () -> readAsync(process.getErrorStream(), buffers[1], failure));
            try (OutputStream stdin = process.getOutputStream()) {
                if (input != null) {
                    stdin.write(input.raw());
                }
            } catch (IOException e) {
                // Child may close stdin early; output/exit still carry the result.
            }
            boolean finished = timeoutMillis <= 0
                    ? waitForever(process)
                    : process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor();
            }
            outReader.join();
            errReader.join();
            if (!finished) {
                return RastaHost.ioError("process timed out after " + timeoutMillis + " ms: "
                        + describe());
            }
            IOException streamError = failure.get();
            if (streamError != null) {
                return RastaHost.ioError(streamError);
            }
            return new RastaProcessOutput(process.exitValue(),
                    buffers[0].toByteArray(), buffers[1].toByteArray());
        } catch (IOException e) {
            return RastaHost.ioError(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RastaHost.ioError(e);
        }
    }

    private static void readAsync(InputStream stream, ByteArrayOutputStream sink,
            AtomicReference<IOException> failure) {
        try (stream) {
            stream.transferTo(sink);
        } catch (IOException e) {
            failure.compareAndSet(null, e);
        }
    }

    private Object spawn() {
        try {
            Process process = builder().start();
            return new RastaProcess(process);
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    private String describe() {
        StringBuilder sb = new StringBuilder(program);
        for (String argument : arguments) {
            sb.append(' ').append(argument);
        }
        return sb.toString();
    }

    /** Locate an executable on PATH (with PATHEXT on Windows). */
    public static Path which(String program) {
        Path direct = Path.of(program);
        if (direct.getParent() != null || direct.isAbsolute()) {
            if (isExecutable(direct)) {
                return direct.toAbsolutePath().normalize();
            }
            return null;
        }
        String pathEnv = getEnv("PATH");
        if (pathEnv == null) {
            return null;
        }
        List<String> names = new ArrayList<>();
        if (isWindows()) {
            String pathext = getEnv("PATHEXT");
            if (pathext == null || pathext.isEmpty()) {
                pathext = ".COM;.EXE;.BAT;.CMD";
            }
            boolean hasExt = program.contains(".");
            if (hasExt) {
                names.add(program);
            }
            for (String ext : pathext.split(";")) {
                if (!ext.isEmpty()) {
                    names.add(program + ext);
                }
            }
        } else {
            names.add(program);
        }
        for (String dir : pathEnv.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))) {
            if (dir.isEmpty()) {
                continue;
            }
            Path base = Path.of(dir);
            for (String name : names) {
                Path candidate = base.resolve(name);
                if (isExecutable(candidate)) {
                    return candidate.toAbsolutePath().normalize();
                }
            }
        }
        return null;
    }

    private static String getEnv(String key) {
        if (!isWindows()) {
            return System.getenv(key);
        }
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static boolean isExecutable(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        return isWindows() || Files.isExecutable(path);
    }

    @Override
    public String toString() {
        return "Command(" + describe() + ")";
    }
}
