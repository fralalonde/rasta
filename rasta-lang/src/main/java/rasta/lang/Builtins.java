package rasta.lang;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipFile;
import rasta.lang.debug.RastaDebugger;

/** Builtin functions. Tiny on purpose. Stdlib grows later. */
public final class Builtins {

    private static final List<String> NAMES = List.of(
            "print", "panic", "Err", "len", "ord", "succ", "pred",
            "discriminant", "reflect", "javaClass", "channel", "atomic",
            "readln", "getenv", "writeRaw", "writeErr", "writeErrLine",
            "bytes", "bytesFromHex", "bytesBuilder",
            "path", "cwdPath", "homePath", "tempDir", "tempFile",
            "command", "which",
            "scriptPath", "argCount", "arg", "exit",
            "hashSha256Bytes", "hashSha256Reader",
            "zipWriter", "zipOpen", "zipOpenBytes", "deflateRaw", "inflateRaw", "crc32",
            "platformOs", "platformArch", "pathSeparator", "utcNow", "formatFloat");

    private Builtins() {
    }

    public static List<String> names() {
        return NAMES;
    }

    public static Map<String, RastaFunction> create(RastaContext context) {
        Map<String, RastaFunction> functions = new LinkedHashMap<>();
        functions.put("print", RastaFunction.builtin("print", 1, (args) -> {
            context.out().println(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("panic", RastaFunction.builtin("panic", 1, (args) -> {
            throw new RastaPanic(RastaValues.display(args[1]));
        }));

        functions.put("Err", RastaFunction.builtin("Err", 1, (args) -> {
            RastaErr error = new RastaErr(args[1]);
            RastaDebugger.error(error);
            return error;
        }));

        functions.put("len", RastaFunction.builtin("len", 1, (args) -> {
            Object value = args[1];
            if (value instanceof String s) {
                return (long) s.length();
            }
            if (value instanceof RastaTuple tuple) {
                return (long) tuple.items().size();
            }
            if (value instanceof RastaBytes bytes) {
                return (long) bytes.length();
            }
            if (value instanceof RastaBytesBuilder builder) {
                return (long) builder.raw().size();
            }
            throw new RastaPanic("len: want Text, Tuple, or Bytes, got "
                    + RastaValues.typeName(value));
        }));

        functions.put("ord", RastaFunction.builtin("ord", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                return (long) e.ordinal();
            }
            throw new RastaPanic("ord: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("succ", RastaFunction.builtin("succ", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() + 1 >= e.type().variants().size()) {
                    throw new RastaPanic("succ: " + e + " is the last " + e.type().name());
                }
                return e.type().variant(e.ordinal() + 1);
            }
            throw new RastaPanic("succ: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("pred", RastaFunction.builtin("pred", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaEnumValue e) {
                if (e.ordinal() == 0) {
                    throw new RastaPanic("pred: " + e + " is the first " + e.type().name());
                }
                return e.type().variant(e.ordinal() - 1);
            }
            throw new RastaPanic("pred: want enum, got " + RastaValues.typeName(value));
        }));

        functions.put("discriminant", RastaFunction.builtin("discriminant", 1, (args) -> {
            Object value = args[1];
            if (value instanceof RastaUnionValue union) {
                return new RastaEnumValue(union.type().tagEnum(),
                        union.variant().name(), union.variant().ordinal());
            }
            throw new RastaPanic("discriminant: want union, got " + RastaValues.typeName(value));
        }));

        functions.put("reflect", RastaFunction.builtin("reflect", 1,
                (args) -> RastaReflection.of(args[1])));

        functions.put("channel", RastaFunction.builtin("channel", 0,
                (args) -> new RastaChannel()));

        functions.put("atomic", RastaFunction.builtin("atomic", 1,
                (args) -> new RastaAtomic(RastaValues.asInt(args[1], "atomic"))));

        functions.put("writeRaw", RastaFunction.builtin("writeRaw", 1, (args) -> {
            if (args[1] instanceof RastaBytes bytes) {
                context.out().write(bytes.raw(), 0, bytes.length());
            } else {
                context.out().print(RastaValues.display(args[1]));
            }
            return RastaValues.UNIT;
        }));

        functions.put("writeErr", RastaFunction.builtin("writeErr", 1, (args) -> {
            if (args[1] instanceof RastaBytes bytes) {
                context.err().write(bytes.raw(), 0, bytes.length());
            } else {
                context.err().print(RastaValues.display(args[1]));
            }
            return RastaValues.UNIT;
        }));

        functions.put("writeErrLine", RastaFunction.builtin("writeErrLine", 1, (args) -> {
            context.err().println(RastaValues.display(args[1]));
            return RastaValues.UNIT;
        }));

        functions.put("readln", RastaFunction.builtin("readln", 0,
                (args) -> context.readLine()));

        functions.put("getenv", RastaFunction.builtin("getenv", 1, (args) -> {
            Object value = args[1];
            if (!(value instanceof String name)) {
                throw new RastaPanic("getenv: want Text, got " + RastaValues.typeName(value));
            }
            String found = System.getenv(name);
            if (found == null && isWindows()) {
                for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
                    if (entry.getKey().equalsIgnoreCase(name)) {
                        found = entry.getValue();
                        break;
                    }
                }
            }
            return found == null ? RastaValues.UNIT : found;
        }));

        functions.put("bytes", RastaFunction.builtin("bytes", 1, (args) ->
                RastaBytes.fromText(RastaHost.text(args, 1, "bytes"))));

        functions.put("bytesFromHex", RastaFunction.builtin("bytesFromHex", 1, (args) -> {
            String hex = RastaHost.text(args, 1, "bytesFromHex");
            RastaBytes parsed = RastaBytes.parseHex(hex);
            return parsed == null ? new RastaErr("invalid hex byte string") : parsed;
        }));

        functions.put("bytesBuilder", RastaFunction.builtin("bytesBuilder", 0,
                (args) -> new RastaBytesBuilder()));

        functions.put("path", RastaFunction.builtin("path", 1,
                (args) -> RastaPath.of(RastaHost.text(args, 1, "path"))));

        functions.put("cwdPath", RastaFunction.builtin("cwdPath", 0,
                (args) -> new RastaPath(Path.of("").toAbsolutePath().normalize())));

        functions.put("homePath", RastaFunction.builtin("homePath", 0,
                (args) -> new RastaPath(Path.of(System.getProperty("user.home")).toAbsolutePath().normalize())));

        functions.put("tempDir", RastaFunction.builtin("tempDir", 1, (args) -> {
            String prefix = RastaHost.text(args, 1, "tempDir");
            try {
                return new RastaPath(Files.createTempDirectory(prefix));
            } catch (IOException | RuntimeException e) {
                return RastaHost.ioError(e);
            }
        }));

        functions.put("tempFile", RastaFunction.builtin("tempFile", 2, (args) -> {
            String prefix = RastaHost.text(args, 1, "tempFile");
            String suffix = RastaHost.text(args, 2, "tempFile");
            try {
                return new RastaPath(Files.createTempFile(prefix, suffix));
            } catch (IOException | RuntimeException e) {
                return RastaHost.ioError(e);
            }
        }));

        functions.put("command", RastaFunction.builtin("command", 1,
                (args) -> new RastaCommand(RastaHost.text(args, 1, "command"))));

        functions.put("which", RastaFunction.builtin("which", 1, (args) -> {
            Path found = RastaCommand.which(RastaHost.text(args, 1, "which"));
            return found == null ? RastaValues.UNIT : new RastaPath(found);
        }));

        functions.put("scriptPath", RastaFunction.builtin("scriptPath", 0,
                (args) -> new RastaPath(RastaScript.path())));

        functions.put("argCount", RastaFunction.builtin("argCount", 0,
                (args) -> (long) RastaScript.args().size()));

        functions.put("arg", RastaFunction.builtin("arg", 1, (args) -> {
            long index = RastaValues.asInt(args[1], "arg");
            List<String> values = RastaScript.args();
            if (index < 0 || index >= values.size()) {
                throw new RastaPanic("arg index out of bounds: " + index + " (count "
                        + values.size() + ")");
            }
            return values.get((int) index);
        }));

        functions.put("exit", RastaFunction.builtin("exit", 1, (args) -> {
            long code = RastaValues.asInt(args[1], "exit");
            throw new RastaExit((int) code);
        }));

        functions.put("hashSha256Bytes", RastaFunction.builtin("hashSha256Bytes", 1, (args) -> {
            RastaBytes bytes = RastaHost.bytes(args, 1, "hashSha256Bytes");
            return sha256Hex(bytes.raw(), bytes.length());
        }));

        functions.put("hashSha256Reader", RastaFunction.builtin("hashSha256Reader", 1, (args) -> {
            RastaReader reader = RastaHost.reader(args, 1, "hashSha256Reader");
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[8192];
                InputStream in = reader.raw();
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    if (read > 0) {
                        digest.update(buffer, 0, read);
                    }
                }
                return HexFormat.of().formatHex(digest.digest());
            } catch (IOException e) {
                return RastaHost.ioError(e);
            } catch (NoSuchAlgorithmException e) {
                throw new RastaPanic("sha256 unavailable: " + e.getMessage());
            }
        }));

        functions.put("zipWriter", RastaFunction.builtin("zipWriter", 1, (args) ->
                new RastaZipWriter(RastaHost.writer(args, 1, "zipWriter"))));

        functions.put("zipOpen", RastaFunction.builtin("zipOpen", 1, (args) -> {
            RastaPath path = RastaHost.path(args, 1, "zipOpen");
            try {
                return new RastaZipReader(new ZipFile(path.raw().toFile()));
            } catch (IOException | RuntimeException e) {
                return RastaHost.ioError(e);
            }
        }));

        functions.put("zipOpenBytes", RastaFunction.builtin("zipOpenBytes", 1, (args) -> {
            RastaBytes bytes = RastaHost.bytes(args, 1, "zipOpenBytes");
            try {
                return new RastaZipReader(bytes.raw());
            } catch (IOException | RuntimeException e) {
                return RastaHost.ioError(e);
            }
        }));

        functions.put("deflateRaw", RastaFunction.builtin("deflateRaw", 1, (args) -> {
            RastaBytes bytes = RastaHost.bytes(args, 1, "deflateRaw");
            Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
            try {
                deflater.setInput(bytes.raw());
                deflater.finish();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                while (!deflater.finished()) {
                    int read = deflater.deflate(buffer);
                    if (read > 0) {
                        out.write(buffer, 0, read);
                    }
                }
                return new RastaBytes(out.toByteArray());
            } finally {
                deflater.end();
            }
        }));

        functions.put("inflateRaw", RastaFunction.builtin("inflateRaw", 1, (args) -> {
            RastaBytes bytes = RastaHost.bytes(args, 1, "inflateRaw");
            Inflater inflater = new Inflater(true);
            try {
                inflater.setInput(bytes.raw());
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                while (!inflater.finished()) {
                    int read = inflater.inflate(buffer);
                    if (read > 0) {
                        out.write(buffer, 0, read);
                    } else if (inflater.needsDictionary()) {
                        return new RastaErr("invalid deflate stream: dictionary required");
                    } else if (inflater.needsInput()) {
                        return new RastaErr("invalid deflate stream: truncated input");
                    }
                }
                return new RastaBytes(out.toByteArray());
            } catch (DataFormatException e) {
                return new RastaErr("invalid deflate stream: " + e.getMessage());
            } finally {
                inflater.end();
            }
        }));

        functions.put("crc32", RastaFunction.builtin("crc32", 1, (args) -> {
            RastaBytes bytes = RastaHost.bytes(args, 1, "crc32");
            CRC32 crc = new CRC32();
            crc.update(bytes.raw());
            return crc.getValue();
        }));

        functions.put("platformOs", RastaFunction.builtin("platformOs", 0, (args) -> {
            String name = System.getProperty("os.name", "").toLowerCase();
            if (name.contains("win")) {
                return "windows";
            }
            if (name.contains("mac") || name.contains("darwin")) {
                return "macos";
            }
            if (name.contains("linux")) {
                return "linux";
            }
            return name;
        }));

        functions.put("platformArch", RastaFunction.builtin("platformArch", 0, (args) -> {
            String arch = System.getProperty("os.arch", "").toLowerCase();
            return switch (arch) {
                case "amd64", "x86_64" -> "x86_64";
                case "aarch64", "arm64" -> "arm64";
                default -> arch;
            };
        }));

        functions.put("pathSeparator", RastaFunction.builtin("pathSeparator", 0,
                (args) -> java.io.File.pathSeparator));

        functions.put("utcNow", RastaFunction.builtin("utcNow", 0, (args) ->
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                        .withZone(java.time.ZoneOffset.UTC)
                        .format(java.time.Instant.now())));

        functions.put("formatFloat", RastaFunction.builtin("formatFloat", 2, (args) -> {
            double value = args[1] instanceof Long l ? (double) l
                    : args[1] instanceof Double d ? d
                    : RastaValues.asFloat(args[1], "formatFloat");
            long digits = RastaValues.asInt(args[2], "formatFloat");
            if (digits < 0 || digits > 20) {
                throw new RastaPanic("formatFloat wants 0..20 decimal digits, got " + digits);
            }
            return String.format(java.util.Locale.ROOT, "%." + digits + "f", value);
        }));

        functions.put("javaClass", JavaFfi.javaClassFunction());
        return functions;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static String sha256Hex(byte[] data, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(data, 0, length);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new RastaPanic("sha256 unavailable: " + e.getMessage());
        }
    }
}
