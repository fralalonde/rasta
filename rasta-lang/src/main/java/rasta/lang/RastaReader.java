package rasta.lang;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Buffered byte reader (Rust Read/ReadLine-style). */
public final class RastaReader implements RastaHostObject {

    private final InputStream in;

    public RastaReader(InputStream in) {
        this.in = in;
    }

    public static RastaReader bytes(RastaBytes bytes) {
        return new RastaReader(new ByteArrayInputStream(bytes.raw()));
    }

    public InputStream raw() {
        return in;
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "read" -> RastaHost.method("read", 1, args -> read((int) count(args, 0, "read")));
            case "readAll" -> RastaHost.method("readAll", 0, args -> readAll());
            case "readExact" -> RastaHost.method("readExact", 1,
                    args -> readExact((int) count(args, 0, "readExact")));
            case "readLine" -> RastaHost.method("readLine", 0, args -> readLine());
            case "close" -> RastaHost.method("close", 0, args -> {
                try {
                    in.close();
                    return RastaValues.UNIT;
                } catch (IOException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "copyTo" -> RastaHost.method("copyTo", 1, args -> copyTo(
                    RastaHost.writer(args, 0, "copyTo")));
            default -> null;
        };
    }

    private static long count(Object[] args, int index, String method) {
        long value = RastaHost.integer(args, index, method);
        if (value < 0 || value > Integer.MAX_VALUE) {
            throw new RastaPanic(method + ": count out of range: " + value);
        }
        return value;
    }

    private Object read(int count) {
        try {
            return new RastaBytes(in.readNBytes(count));
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    private Object readAll() {
        try {
            return new RastaBytes(in.readAllBytes());
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    private Object readExact(int count) {
        try {
            byte[] data = in.readNBytes(count);
            if (data.length != count) {
                return RastaHost.ioError("unexpected end of stream: wanted " + count
                        + " bytes, got " + data.length);
            }
            return new RastaBytes(data);
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    private Object readLine() {
        try {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            while (true) {
                int b = in.read();
                if (b < 0) {
                    if (line.size() == 0) {
                        return RastaValues.UNIT;
                    }
                    break;
                }
                if (b == '\n') {
                    break;
                }
                line.write(b);
            }
            byte[] data = line.toByteArray();
            int length = data.length;
            if (length > 0 && data[length - 1] == '\r') {
                length--;
            }
            return new String(data, 0, length, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    private Object copyTo(RastaWriter writer) {
        try {
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                writer.raw().write(buffer, 0, read);
                total += read;
            }
            return total;
        } catch (IOException e) {
            return RastaHost.ioError(e);
        }
    }

    @Override
    public String toString() {
        return "Reader";
    }
}
