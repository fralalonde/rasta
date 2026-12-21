package rasta.lang;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** JDK ZipFile/ZipInputStream reader with safe extraction and stream access. */
public final class RastaZipReader implements RastaHostObject {

    private final ZipFile zipFile;
    private final Map<String, byte[]> memoryEntries;

    public RastaZipReader(ZipFile zipFile) {
        this.zipFile = zipFile;
        this.memoryEntries = null;
    }

    public RastaZipReader(byte[] data) throws IOException {
        this.zipFile = null;
        this.memoryEntries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(data),
                StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    memoryEntries.put(entry.getName(), in.readAllBytes());
                } else {
                    memoryEntries.put(entry.getName(), null);
                }
                in.closeEntry();
            }
        }
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "namesReader" -> RastaHost.method("namesReader", 0, args -> namesReader());
            case "contains" -> RastaHost.method("contains", 1, args -> contains(
                    RastaHost.text(args, 0, "contains")));
            case "read" -> RastaHost.method("read", 1, args -> read(
                    RastaHost.text(args, 0, "read")));
            case "extract" -> RastaHost.method("extract", 2, args -> extractOne(
                    RastaHost.text(args, 0, "extract"),
                    RastaHost.path(args, 1, "extract").raw()));
            case "extractTo" -> RastaHost.method("extractTo", 1, args -> extractTo(
                    RastaHost.path(args, 0, "extractTo").raw(), null));
            case "extractPrefix" -> RastaHost.method("extractPrefix", 2, args -> extractTo(
                    RastaHost.path(args, 1, "extractPrefix").raw(),
                    RastaHost.text(args, 0, "extractPrefix")));
            case "close" -> RastaHost.method("close", 0, args -> {
                try {
                    close();
                    return RastaValues.UNIT;
                } catch (IOException e) {
                    return RastaHost.ioError(e);
                }
            });
            default -> null;
        };
    }

    private void close() throws IOException {
        if (zipFile != null) {
            zipFile.close();
        }
    }

    private List<String> names() {
        List<String> names = new ArrayList<>();
        if (memoryEntries != null) {
            names.addAll(memoryEntries.keySet());
            return names;
        }
        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        while (entries.hasMoreElements()) {
            names.add(entries.nextElement().getName());
        }
        return names;
    }

    private Object namesReader() {
        StringBuilder names = new StringBuilder();
        for (String name : names()) {
            names.append(name).append('\n');
        }
        return new RastaReader(new ByteArrayInputStream(
                names.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private boolean contains(String name) {
        if (memoryEntries != null) {
            return memoryEntries.containsKey(name);
        }
        return zipFile.getEntry(name) != null;
    }

    private Object read(String name) {
        try {
            byte[] data = readBytes(name);
            return data == null ? RastaHost.ioError("zip entry missing: " + name)
                    : new RastaBytes(data);
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private byte[] readBytes(String name) throws IOException {
        if (memoryEntries != null) {
            return memoryEntries.get(name);
        }
        ZipEntry entry = zipFile.getEntry(name);
        if (entry == null || entry.isDirectory()) {
            return null;
        }
        try (InputStream in = zipFile.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    private boolean isDirectory(String name) {
        if (memoryEntries != null && memoryEntries.containsKey(name)) {
            return memoryEntries.get(name) == null;
        }
        if (zipFile != null) {
            ZipEntry entry = zipFile.getEntry(name);
            return entry != null && entry.isDirectory();
        }
        return name.endsWith("/");
    }

    private Object extractOne(String name, Path destination) {
        try {
            extract(name, destination, null);
            return RastaValues.UNIT;
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private Object extractTo(Path destination, String prefix) {
        try {
            Files.createDirectories(destination);
            int count = 0;
            for (String name : names()) {
                if (prefix != null) {
                    if (!name.startsWith(prefix)) {
                        continue;
                    }
                }
                byte[] data = readBytes(name);
                boolean directory = data == null || name.endsWith("/");
                if (extract(name, destination, prefix)) {
                    count++;
                }
            }
            return (long) count;
        } catch (IOException | RuntimeException e) {
            return RastaHost.ioError(e);
        }
    }

    private boolean extract(String name, Path destination, String prefix) throws IOException {
        String relativeName = name;
        if (prefix != null) {
            relativeName = name.substring(prefix.length());
            while (relativeName.startsWith("/")) {
                relativeName = relativeName.substring(1);
            }
            if (relativeName.isEmpty()) {
                return false;
            }
        }
        String safe = relativeName.replace('\\', '/');
        if (safe.startsWith("/") || safe.matches("^[A-Za-z]:.*")) {
            throw new IOException("unsafe zip entry path: " + name);
        }
        for (String part : safe.split("/")) {
            if ("..".equals(part)) {
                throw new IOException("unsafe zip entry path: " + name);
            }
        }
        Path root = destination.toAbsolutePath().normalize();
        Path target = root.resolve(safe).normalize();
        if (!target.startsWith(root)) {
            throw new IOException("unsafe zip entry path: " + name);
        }
        if (name.endsWith("/") || isDirectory(name)) {
            Files.createDirectories(target);
            return false;
        }
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        byte[] data;
        if (memoryEntries != null) {
            data = memoryEntries.get(name);
        } else {
            ZipEntry entry = zipFile.getEntry(name);
            if (entry == null) {
                return false;
            }
            try (InputStream in = zipFile.getInputStream(entry)) {
                Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        }
        if (data != null) {
            Files.write(target, data);
            return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "ZipReader(" + names().size() + " entries)";
    }
}
