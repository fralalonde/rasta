package rasta.lang;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Buffered byte writer (Rust Write-style). */
public final class RastaWriter implements RastaHostObject {

    private final OutputStream out;

    public RastaWriter(OutputStream out) {
        this.out = out;
    }

    public OutputStream raw() {
        return out;
    }

    public Object writeBytes(RastaBytes bytes) {
        try {
            out.write(bytes.raw());
            return RastaValues.UNIT;
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "write" -> RastaHost.method("write", 1,
                    args -> writeBytes(RastaHost.bytes(args, 0, "write")));
            case "writeByte" -> RastaHost.method("writeByte", 1, args -> {
                long value = RastaHost.integer(args, 0, "writeByte");
                if (value < 0 || value > 255) {
                    throw new RastaPanic("Writer.writeByte wants 0..255, got " + value);
                }
                try {
                    out.write((int) value);
                    return RastaValues.UNIT;
                } catch (IOException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "writeText" -> RastaHost.method("writeText", 1, args ->
                    writeBytes(new RastaBytes(RastaHost.text(args, 0, "writeText")
                            .getBytes(StandardCharsets.UTF_8))));
            case "flush" -> RastaHost.method("flush", 0, args -> {
                try {
                    out.flush();
                    return RastaValues.UNIT;
                } catch (IOException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "close" -> RastaHost.method("close", 0, args -> {
                try {
                    out.close();
                    return RastaValues.UNIT;
                } catch (IOException e) {
                    return RastaHost.ioError(e);
                }
            });
            default -> null;
        };
    }

    @Override
    public String toString() {
        return "Writer";
    }
}
