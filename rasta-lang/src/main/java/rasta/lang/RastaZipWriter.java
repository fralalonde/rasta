package rasta.lang;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/** Streaming deterministic ZIP writer using JDK CRC32 and Deflater. */
public final class RastaZipWriter implements RastaHostObject {

    private static final int DOS_TIME = 0;
    private static final int DOS_DATE = (1 << 5) | 1; // 1980-01-01

    private final RastaWriter out;
    private final ByteArrayOutputStream central = new ByteArrayOutputStream();
    private int count = 0;
    private long offset = 0;
    private boolean finished = false;

    public RastaZipWriter(RastaWriter out) {
        this.out = out;
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "addBytes" -> RastaHost.method("addBytes", 3, args -> add(
                    RastaHost.text(args, 0, "addBytes"),
                    RastaHost.bytes(args, 1, "addBytes"),
                    RastaHost.bool(args, 2, "addBytes")));
            case "addText" -> RastaHost.method("addText", 3, args -> add(
                    RastaHost.text(args, 0, "addText"),
                    RastaBytes.fromText(RastaHost.text(args, 1, "addText")),
                    RastaHost.bool(args, 2, "addText")));
            case "addFile" -> RastaHost.method("addFile", 3, args -> {
                RastaPath path = RastaHost.path(args, 1, "addFile");
                try {
                    return add(RastaHost.text(args, 0, "addFile"),
                            new RastaBytes(Files.readAllBytes(path.raw())),
                            RastaHost.bool(args, 2, "addFile"));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "addReader" -> RastaHost.method("addReader", 3, args -> {
                RastaReader reader = RastaHost.reader(args, 1, "addReader");
                try {
                    return add(RastaHost.text(args, 0, "addReader"),
                            new RastaBytes(reader.raw().readAllBytes()),
                            RastaHost.bool(args, 2, "addReader"));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "finish" -> RastaHost.method("finish", 0, args -> finish());
            default -> null;
        };
    }

    private Object add(String name, RastaBytes data, boolean executable) {
        if (finished) {
            return RastaHost.ioError("zip writer already finished");
        }
        try {
            writeEntry(name, data.raw(), executable);
            return RastaValues.UNIT;
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private void writeEntry(String name, byte[] data, boolean executable) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > 0xFFFF) {
            throw new IOException("zip entry name too long");
        }
        if ((long) data.length > 0xFFFFFFFFL) {
            throw new IOException("zip64 entry not supported");
        }
        CRC32 crc = new CRC32();
        crc.update(data);
        long crcValue = crc.getValue();
        byte[] compressed = deflateRaw(data);
        long localOffset = offset;
        boolean canDeflate = compressed.length < data.length;
        long method = canDeflate ? 8L : 0L;
        byte[] payload = canDeflate ? compressed : data;
        int flags = 0x0800; // UTF-8 names

        ByteArrayOutputStream local = new ByteArrayOutputStream();
        le32(local, 0x04034b50L);
        le16(local, 20);
        le16(local, flags);
        le16(local, (int) method);
        le16(local, DOS_TIME);
        le16(local, DOS_DATE);
        le32(local, crcValue);
        le32(local, payload.length);
        le32(local, data.length);
        le16(local, nameBytes.length);
        le16(local, 0);
        local.write(nameBytes, 0, nameBytes.length);
        local.write(payload, 0, payload.length);
        write(local.toByteArray());
        offset += local.size();

        int mode = executable ? 0100755 : 0100644;
        ByteArrayOutputStream c = new ByteArrayOutputStream();
        le32(c, 0x02014b50L);
        le16(c, (3 << 8) | 20); // Unix, version 2.0
        le16(c, 20);
        le16(c, flags);
        le16(c, (int) method);
        le16(c, DOS_TIME);
        le16(c, DOS_DATE);
        le32(c, crcValue);
        le32(c, payload.length);
        le32(c, data.length);
        le16(c, nameBytes.length);
        le16(c, 0); // extra
        le16(c, 0); // comment
        le16(c, 0); // disk
        le16(c, 0); // internal attrs
        le32(c, ((long) mode) << 16);
        le32(c, localOffset);
        c.write(nameBytes, 0, nameBytes.length);
        central.write(c.toByteArray(), 0, c.size());
        count++;
    }

    private Object finish() {
        if (finished) {
            return RastaHost.ioError("zip writer already finished");
        }
        try {
            finished = true;
            byte[] centralBytes = central.toByteArray();
            write(centralBytes);
            long centralOffset = offset;
            offset += centralBytes.length;
            ByteArrayOutputStream eocd = new ByteArrayOutputStream();
            le32(eocd, 0x06054b50L);
            le16(eocd, 0);
            le16(eocd, 0);
            le16(eocd, count);
            le16(eocd, count);
            le32(eocd, centralBytes.length);
            le32(eocd, centralOffset);
            le16(eocd, 0);
            write(eocd.toByteArray());
            out.raw().flush();
            return RastaValues.UNIT;
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private void write(byte[] bytes) throws IOException {
        Object result = out.writeBytes(new RastaBytes(bytes));
        if (result instanceof RastaErr err) {
            throw new IOException(RastaValues.display(err.value()));
        }
    }

    private static byte[] deflateRaw(byte[] data) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(32, data.length));
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                int read = deflater.deflate(buffer);
                if (read > 0) {
                    out.write(buffer, 0, read);
                }
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void le16(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >>> 8) & 0xff);
    }

    private static void le32(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xff));
        out.write((int) ((value >>> 8) & 0xff));
        out.write((int) ((value >>> 16) & 0xff));
        out.write((int) ((value >>> 24) & 0xff));
    }

    @Override
    public String toString() {
        return "ZipWriter(" + count + " entries)";
    }
}
