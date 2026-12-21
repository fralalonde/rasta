package rasta.lang;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Java NIO Path plus Files operations and Rust-like path helpers. */
public final class RastaPath implements RastaHostObject {

    private final Path path;

    public RastaPath(Path path) {
        this.path = path;
    }

    public static RastaPath of(String text) {
        return new RastaPath(Path.of(text));
    }

    public Path raw() {
        return path;
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "text" -> RastaHost.method("text", 0, args -> path.toString());
            case "toString" -> RastaHost.method("toString", 0, args -> path.toString());
            case "name" -> RastaHost.method("name", 0, args -> {
                Path fileName = path.getFileName();
                return fileName == null ? RastaValues.UNIT : fileName.toString();
            });
            case "parent" -> RastaHost.method("parent", 0, args -> {
                Path parent = path.getParent();
                return parent == null ? RastaValues.UNIT : new RastaPath(parent);
            });
            case "stem" -> RastaHost.method("stem", 0, args -> stem());
            case "extension" -> RastaHost.method("extension", 0, args -> extension());
            case "isAbsolute" -> RastaHost.method("isAbsolute", 0, args -> path.isAbsolute());
            case "isExecutable" -> RastaHost.method("isExecutable", 0,
                    args -> Files.isExecutable(path));
            case "expandUser" -> RastaHost.method("expandUser", 0, args -> {
                String text = path.toString();
                if ("~".equals(text) || text.startsWith("~/") || text.startsWith("~\\")) {
                    Path home = Path.of(System.getProperty("user.home"));
                    String rest = text.length() == 1 ? "" : text.substring(2);
                    return new RastaPath(rest.isEmpty() ? home.normalize()
                            : home.resolve(rest).normalize());
                }
                return this;
            });
            case "normalize" -> RastaHost.method("normalize", 0,
                    args -> new RastaPath(path.normalize()));
            case "absolute" -> RastaHost.method("absolute", 0,
                    args -> new RastaPath(path.toAbsolutePath().normalize()));
            case "real" -> RastaHost.method("real", 0, args -> {
                try {
                    return new RastaPath(path.toRealPath());
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "join", "resolve" -> RastaHost.method(name, 1, args -> {
                RastaPath other = RastaHost.path(args, 0, name);
                return new RastaPath(path.resolve(other.path));
            });
            case "relativeTo" -> RastaHost.method("relativeTo", 1, args -> {
                RastaPath base = RastaHost.path(args, 0, "relativeTo");
                try {
                    return new RastaPath(base.path.relativize(path));
                } catch (IllegalArgumentException e) {
                    return RastaHost.ioError("relativeTo: " + e.getMessage());
                }
            });
            case "startsWith" -> RastaHost.method("startsWith", 1, args -> {
                RastaPath other = RastaHost.path(args, 0, "startsWith");
                return path.startsWith(other.path);
            });
            case "endsWith" -> RastaHost.method("endsWith", 1, args -> {
                RastaPath other = RastaHost.path(args, 0, "endsWith");
                return path.endsWith(other.path);
            });
            case "asPosix" -> RastaHost.method("asPosix", 0,
                    args -> path.toString().replace('\\', '/'));
            case "exists" -> RastaHost.method("exists", 0,
                    args -> Files.exists(path));
            case "isFile" -> RastaHost.method("isFile", 0,
                    args -> Files.isRegularFile(path));
            case "isDirectory" -> RastaHost.method("isDirectory", 0,
                    args -> Files.isDirectory(path));
            case "size" -> RastaHost.method("size", 0, args -> {
                try {
                    return Files.size(path);
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "lastModified" -> RastaHost.method("lastModified", 0, args -> {
                try {
                    return Files.getLastModifiedTime(path).toMillis();
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "createDir" -> RastaHost.method("createDir", 0, args -> {
                try {
                    Files.createDirectory(path);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "createDirs" -> RastaHost.method("createDirs", 0, args -> {
                try {
                    Files.createDirectories(path);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "remove" -> RastaHost.method("remove", 0, args -> {
                try {
                    Files.deleteIfExists(path);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "removeTree" -> RastaHost.method("removeTree", 0, args -> {
                try {
                    removeTree(path);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "copyTo" -> RastaHost.method("copyTo", 1, args -> {
                RastaPath destination = RastaHost.path(args, 0, "copyTo");
                try {
                    Files.copy(path, destination.path,
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "copyTree" -> RastaHost.method("copyTree", 1, args -> {
                RastaPath destination = RastaHost.path(args, 0, "copyTree");
                try {
                    copyTree(path, destination.path);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "moveTo" -> RastaHost.method("moveTo", 1, args -> {
                RastaPath destination = RastaHost.path(args, 0, "moveTo");
                try {
                    Files.move(path, destination.path, StandardCopyOption.REPLACE_EXISTING);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "chmod" -> RastaHost.method("chmod", 1, args -> {
                long mode = RastaHost.integer(args, 0, "chmod");
                try {
                    Files.setPosixFilePermissions(path, permissions(mode));
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "readBytes" -> RastaHost.method("readBytes", 0, args -> {
                try {
                    return new RastaBytes(Files.readAllBytes(path));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "writeBytes" -> RastaHost.method("writeBytes", 1, args -> {
                RastaBytes bytes = RastaHost.bytes(args, 0, "writeBytes");
                try {
                    Files.write(path, bytes.raw(), StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "appendBytes" -> RastaHost.method("appendBytes", 1, args -> {
                RastaBytes bytes = RastaHost.bytes(args, 0, "appendBytes");
                try {
                    Files.write(path, bytes.raw(), StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "readText" -> RastaHost.method("readText", 0, args -> {
                try {
                    return Files.readString(path, StandardCharsets.UTF_8);
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "writeText" -> RastaHost.method("writeText", 1, args -> {
                String text = RastaHost.text(args, 0, "writeText");
                try {
                    Files.writeString(path, text, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "appendText" -> RastaHost.method("appendText", 1, args -> {
                String text = RastaHost.text(args, 0, "appendText");
                try {
                    Files.writeString(path, text, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    return RastaValues.UNIT;
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "reader" -> RastaHost.method("reader", 0, args -> {
                try {
                    return new RastaReader(new BufferedInputStream(Files.newInputStream(path)));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "writer" -> RastaHost.method("writer", 0, args -> {
                try {
                    return new RastaWriter(new BufferedOutputStream(Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE)));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "appendWriter" -> RastaHost.method("appendWriter", 0, args -> {
                try {
                    return new RastaWriter(new BufferedOutputStream(Files.newOutputStream(path,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND)));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "list" -> RastaHost.method("list", 0, args -> list(false));
            case "walk" -> RastaHost.method("walk", 0, args -> list(true));
            case "tempDir" -> RastaHost.method("tempDir", 1, args -> {
                String prefix = RastaHost.text(args, 0, "tempDir");
                try {
                    Files.createDirectories(path);
                    return new RastaPath(Files.createTempDirectory(path, prefix));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            case "tempFile" -> RastaHost.method("tempFile", 2, args -> {
                String prefix = RastaHost.text(args, 0, "tempFile");
                String suffix = RastaHost.text(args, 1, "tempFile");
                try {
                    Files.createDirectories(path);
                    return new RastaPath(Files.createTempFile(path, prefix, suffix));
                } catch (IOException | RuntimeException e) {
                    return RastaHost.ioError(e);
                }
            });
            default -> null;
        };
    }

    private Object stem() {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return RastaValues.UNIT;
        }
        String text = fileName.toString();
        int dot = text.lastIndexOf('.');
        return dot > 0 ? text.substring(0, dot) : text;
    }

    private Object extension() {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return RastaValues.UNIT;
        }
        String text = fileName.toString();
        int dot = text.lastIndexOf('.');
        if (dot <= 0 || dot == text.length() - 1) {
            return RastaValues.UNIT;
        }
        return text.substring(dot + 1);
    }

    private Object list(boolean recursive) {
        try {
            List<Path> paths;
            if (recursive) {
                try (Stream<Path> stream = Files.walk(path)) {
                    paths = stream.filter(p -> !p.equals(path))
                            .sorted(Comparator.comparing(Path::toString))
                            .toList();
                }
            } else {
                if (!Files.isDirectory(path)) {
                    return RastaHost.ioError("not a directory: " + path);
                }
                paths = new ArrayList<>();
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
                    for (Path entry : entries) {
                        paths.add(entry);
                    }
                }
                paths.sort(Comparator.comparing(Path::toString));
            }
            return new RastaPathIter(paths);
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private static void removeTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(root);
            return;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path item : paths) {
                Files.deleteIfExists(item);
            }
        }
    }

    private static void copyTree(Path source, Path destination) throws IOException {
        if (!Files.isDirectory(source)) {
            throw new IOException("not a directory: " + source);
        }
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path item : stream.toList()) {
                Path target = destination.resolve(source.relativize(item));
                if (Files.isDirectory(item)) {
                    Files.createDirectories(target);
                } else {
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.copy(item, target, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }

    private static Set<PosixFilePermission> permissions(long mode) {
        if (mode < 0 || mode > 0777) {
            throw new IllegalArgumentException("chmod wants a mode in 0..0777, got " + mode);
        }
        Set<PosixFilePermission> permissions = EnumSet.noneOf(PosixFilePermission.class);
        if ((mode & 0400) != 0) permissions.add(PosixFilePermission.OWNER_READ);
        if ((mode & 0200) != 0) permissions.add(PosixFilePermission.OWNER_WRITE);
        if ((mode & 0100) != 0) permissions.add(PosixFilePermission.OWNER_EXECUTE);
        if ((mode & 0040) != 0) permissions.add(PosixFilePermission.GROUP_READ);
        if ((mode & 0020) != 0) permissions.add(PosixFilePermission.GROUP_WRITE);
        if ((mode & 0010) != 0) permissions.add(PosixFilePermission.GROUP_EXECUTE);
        if ((mode & 0004) != 0) permissions.add(PosixFilePermission.OTHERS_READ);
        if ((mode & 0002) != 0) permissions.add(PosixFilePermission.OTHERS_WRITE);
        if ((mode & 0001) != 0) permissions.add(PosixFilePermission.OTHERS_EXECUTE);
        return permissions;
    }

    @Override
    public String toString() {
        return path.toString();
    }
}
