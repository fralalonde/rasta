package rasta.lang;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;

/** A spawned child process with byte-stream stdin/stdout/stderr handles. */
public final class RastaProcess implements RastaHostObject {

    private final Process process;
    private final RastaWriter stdin;
    private final RastaReader stdout;
    private final RastaReader stderr;

    public RastaProcess(Process process) {
        this.process = process;
        this.stdin = new RastaWriter(new BufferedOutputStream(process.getOutputStream()));
        this.stdout = new RastaReader(new BufferedInputStream(process.getInputStream()));
        this.stderr = new RastaReader(new BufferedInputStream(process.getErrorStream()));
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "stdin" -> stdin;
            case "stdout" -> stdout;
            case "stderr" -> stderr;
            case "wait" -> RastaHost.method("wait", 0, args -> {
                try {
                    return (long) process.waitFor();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return RastaHost.ioError(e);
                }
            });
            case "waitTimeout" -> RastaHost.method("waitTimeout", 1, args -> {
                long millis = RastaHost.integer(args, 0, "waitTimeout");
                if (millis < 0) {
                    throw new RastaPanic("waitTimeout wants non-negative millis, got " + millis);
                }
                try {
                    return process.waitFor(millis, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return RastaHost.ioError(e);
                }
            });
            case "exitCode" -> RastaHost.method("exitCode", 0, args -> {
                if (process.isAlive()) {
                    return RastaValues.UNIT;
                }
                return (long) process.exitValue();
            });
            case "kill" -> RastaHost.method("kill", 0, args -> {
                process.destroyForcibly();
                return RastaValues.UNIT;
            });
            case "isAlive" -> RastaHost.method("isAlive", 0, args -> process.isAlive());
            default -> null;
        };
    }

    @Override
    public String toString() {
        return "Process(pid=" + process.pid() + ")";
    }
}
