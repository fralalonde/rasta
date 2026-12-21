package rasta.lang;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Mutable byte builder (Rust Vec<u8>-style). */
public final class RastaBytesBuilder implements RastaHostObject {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    public ByteArrayOutputStream raw() {
        return out;
    }

    public RastaBytes build() {
        return new RastaBytes(out.toByteArray());
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "length" -> (long) out.size();
            case "push" -> RastaHost.method("push", 1, args -> {
                long value = RastaHost.integer(args, 0, "push");
                if (value < 0 || value > 255) {
                    throw new RastaPanic("BytesBuilder.push wants a byte 0..255, got " + value);
                }
                out.write((int) value);
                return RastaValues.UNIT;
            });
            case "extend" -> RastaHost.method("extend", 1, args -> {
                byte[] data = RastaHost.bytes(args, 0, "extend").raw();
                out.write(data, 0, data.length);
                return RastaValues.UNIT;
            });
            case "write" -> RastaHost.method("write", 1, args -> {
                byte[] data = RastaHost.bytes(args, 0, "write").raw();
                out.write(data, 0, data.length);
                return RastaValues.UNIT;
            });
            case "writeText" -> RastaHost.method("writeText", 1, args -> {
                byte[] data = RastaHost.text(args, 0, "writeText")
                        .getBytes(StandardCharsets.UTF_8);
                out.write(data, 0, data.length);
                return RastaValues.UNIT;
            });
            case "writeU16Le" -> RastaHost.method("writeU16Le", 1, args -> {
                long value = RastaHost.integer(args, 0, "writeU16Le");
                out.write((int) (value & 0xff));
                out.write((int) ((value >>> 8) & 0xff));
                return RastaValues.UNIT;
            });
            case "writeU32Le" -> RastaHost.method("writeU32Le", 1, args -> {
                long value = RastaHost.integer(args, 0, "writeU32Le");
                for (int i = 0; i < 4; i++) {
                    out.write((int) ((value >>> (8 * i)) & 0xff));
                }
                return RastaValues.UNIT;
            });
            case "writeU64Le" -> RastaHost.method("writeU64Le", 1, args -> {
                long value = RastaHost.integer(args, 0, "writeU64Le");
                for (int i = 0; i < 8; i++) {
                    out.write((int) ((value >>> (8 * i)) & 0xff));
                }
                return RastaValues.UNIT;
            });
            case "build" -> RastaHost.method("build", 0, args -> build());
            case "clear" -> RastaHost.method("clear", 0, args -> {
                out.reset();
                return RastaValues.UNIT;
            });
            case "writer" -> RastaHost.method("writer", 0, args -> new RastaWriter(nonClosing(out)));
            default -> null;
        };
    }

    private static OutputStream nonClosing(ByteArrayOutputStream out) {
        return new OutputStream() {
            @Override
            public void write(int b) {
                out.write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                out.write(b, off, len);
            }

            @Override
            public void flush() {
                try {
                    out.flush();
                } catch (java.io.IOException ignored) {
                    // ByteArrayOutputStream never throws.
                }
            }

            @Override
            public void close() {
                flush();
            }
        };
    }

    @Override
    public String toString() {
        return "BytesBuilder(" + out.size() + ")";
    }
}
