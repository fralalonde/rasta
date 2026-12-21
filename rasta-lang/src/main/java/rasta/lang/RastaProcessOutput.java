package rasta.lang;

/** Captured result of Command.output(). */
public final class RastaProcessOutput implements RastaHostObject {

    private final int status;
    private final RastaBytes stdout;
    private final RastaBytes stderr;

    public RastaProcessOutput(int status, byte[] stdout, byte[] stderr) {
        this.status = status;
        this.stdout = new RastaBytes(stdout);
        this.stderr = new RastaBytes(stderr);
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "status" -> (long) status;
            case "stdout" -> stdout;
            case "stderr" -> stderr;
            default -> null;
        };
    }

    @Override
    public String toString() {
        return "ProcessOutput(status=" + status + ", stdout=" + stdout.length()
                + ", stderr=" + stderr.length() + ")";
    }
}
