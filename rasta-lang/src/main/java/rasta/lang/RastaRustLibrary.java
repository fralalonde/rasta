package rasta.lang;

import com.oracle.truffle.api.CompilerDirectives;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Loads a Rust cdylib through the stable Rust FFI ABI v1.
 *
 * <p>Every exported function has the C signature
 * {@code int32_t fn(const RastaValue* args, uint32_t argc, RastaValue* out)}.
 * Status 0 is Ok, 1 is Err (out is the payload), 2 is panic (out carries the
 * message). Values cross the boundary as explicit tagged structs; handles are
 * caller-owned until {@code .release()} calls {@code rasta_ffi_drop_handle}.</p>
 */
public final class RastaRustLibrary {

    public static final int ABI_VERSION = 1;

    public static final int TAG_UNIT = 0;
    public static final int TAG_INT = 1;
    public static final int TAG_FLOAT = 2;
    public static final int TAG_BOOL = 3;
    public static final int TAG_TEXT = 4;
    public static final int TAG_HANDLE = 5;

    public static final int FLAG_BORROWED = 1;
    public static final int FLAG_OWNED = 2;

    public static final int STATUS_OK = 0;
    public static final int STATUS_ERR = 1;
    public static final int STATUS_PANIC = 2;

    private static final long VALUE_SIZE = 24L;
    private static final long OFFSET_TAG = 0L;
    private static final long OFFSET_FLAGS = 4L;
    private static final long OFFSET_PAYLOAD = 8L;
    private static final long OFFSET_LENGTH = 16L;

    private static final StructLayout VALUE_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("tag"),
            ValueLayout.JAVA_INT.withName("flags"),
            ValueLayout.JAVA_LONG.withName("payload"),
            ValueLayout.JAVA_LONG.withName("length"));
    private static final Map<Path, RastaRustLibrary> LOADED = new ConcurrentHashMap<>();

    private final Path path;
    private final Arena arena;
    private final SymbolLookup lookup;
    private final Linker linker;
    private final Map<String, RastaRustFunction> functions = new ConcurrentHashMap<>();
    private final MethodHandle releaseHandle;
    private final MethodHandle dropHandle;
    private final MethodHandle abiVersionHandle;

    private RastaRustLibrary(Path path) {
        this.path = path;
        this.arena = Arena.ofAuto();
        this.linker = Linker.nativeLinker();
        try {
            this.lookup = SymbolLookup.libraryLookup(path, arena);
        } catch (RuntimeException | LinkageError e) {
            throw new RastaPanic("rustLibrary: cannot load " + path + ": " + e.getMessage());
        }
        this.releaseHandle = optionalFunction("rasta_ffi_release",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        this.dropHandle = optionalFunction("rasta_ffi_drop_handle",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
        this.abiVersionHandle = optionalFunction("rasta_ffi_abi_version",
                FunctionDescriptor.of(ValueLayout.JAVA_INT));
        if (abiVersionHandle != null) {
            try {
                int version = (int) abiVersionHandle.invokeWithArguments();
                if (version != ABI_VERSION) {
                    throw new RastaPanic("rustLibrary: unsupported Rust FFI ABI version "
                            + version + " (want " + ABI_VERSION + ")");
                }
            } catch (RastaPanic panic) {
                throw panic;
            } catch (Throwable throwable) {
                throw new RastaPanic("rustLibrary: cannot read ABI version: " + messageOf(throwable));
            }
        }
    }

    @CompilerDirectives.TruffleBoundary
    public static RastaRustLibrary load(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new RastaPanic("rustLibrary: want a library path");
        }
        Path path = resolvePath(rawPath);
        RastaRustLibrary existing = LOADED.get(path);
        if (existing != null) {
            return existing;
        }
        RastaRustLibrary loaded;
        try {
            loaded = new RastaRustLibrary(path);
        } catch (RastaPanic panic) {
            throw panic;
        } catch (RuntimeException e) {
            throw new RastaPanic("rustLibrary: cannot load " + path + ": " + e.getMessage());
        }
        RastaRustLibrary raced = LOADED.putIfAbsent(path, loaded);
        return raced == null ? loaded : raced;
    }

    public Path path() {
        return path;
    }

    public RastaRustFunction member(String name) {
        return functions.computeIfAbsent(name, this::resolveFunction);
    }

    private RastaRustFunction resolveFunction(String name) {
        List<String> candidates = new ArrayList<>();
        candidates.add("rasta_" + name);
        String snake = camelToSnake(name);
        if (!snake.equals(name)) {
            candidates.add("rasta_" + snake);
            candidates.add(snake);
        }
        candidates.add(name);
        for (String symbol : candidates) {
            if ("rasta_ffi_release".equals(symbol) || "rasta_ffi_drop_handle".equals(symbol)) {
                continue;
            }
            MemorySegment address = lookup.find(symbol).orElse(null);
            if (address != null) {
                MethodHandle handle = linker.downcallHandle(address, FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS));
                return new RastaRustFunction(name, args -> invoke(handle, args));
            }
        }
        throw new RastaPanic("rustLibrary: symbol not found for ." + name + " in " + path.getFileName());
    }

    private static String camelToSnake(String name) {
        StringBuilder out = new StringBuilder(name.length() + 4);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0 && (Character.isLowerCase(name.charAt(i - 1))
                        || Character.isDigit(name.charAt(i - 1)))) {
                    out.append('_');
                }
                out.append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private MethodHandle optionalFunction(String symbol, FunctionDescriptor descriptor) {
        MemorySegment address = lookup.find(symbol).orElse(null);
        if (address == null) {
            return null;
        }
        return linker.downcallHandle(address, descriptor);
    }

    void dropHandle(long id) {
        if (dropHandle == null) {
            throw new RastaPanic("rustLibrary: " + path.getFileName()
                    + " does not export rasta_ffi_drop_handle");
        }
        try {
            int status = (int) dropHandle.invokeWithArguments(id);
            if (status != STATUS_OK) {
                throw new RastaPanic("rustLibrary: drop handle failed with status " + status);
            }
        } catch (RastaPanic panic) {
            throw panic;
        } catch (Throwable throwable) {
            throw new RastaPanic("rustLibrary: drop handle failed: " + messageOf(throwable));
        }
    }

    @CompilerDirectives.TruffleBoundary
    private Object invoke(MethodHandle handle, Object[] rawArgs) {
        int argc = Math.max(0, rawArgs.length - 1);
        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment argsSegment = callArena.allocate(VALUE_SIZE * Math.max(1, argc), 8);
            for (int i = 0; i < argc; i++) {
                writeArgument(callArena, argsSegment.asSlice(i * VALUE_SIZE, VALUE_SIZE), rawArgs[i + 1]);
            }
            MemorySegment out = callArena.allocate(VALUE_SIZE, 8);
            out.fill((byte) 0);
            int status;
            try {
                status = (int) handle.invokeWithArguments(argsSegment, argc, out);
            } catch (Throwable throwable) {
                throw new RastaPanic("rustLibrary: call failed: " + messageOf(throwable));
            }
            int tag = out.get(ValueLayout.JAVA_INT, OFFSET_TAG);
            int flags = out.get(ValueLayout.JAVA_INT, OFFSET_FLAGS);
            long payload = out.get(ValueLayout.JAVA_LONG, OFFSET_PAYLOAD);
            long length = out.get(ValueLayout.JAVA_LONG, OFFSET_LENGTH);
            Object value = decode(tag, flags, payload, length, out);
            return switch (status) {
                case STATUS_OK -> value;
                case STATUS_ERR -> new RastaErr(value);
                case STATUS_PANIC -> throw new RastaPanic(panicMessage(value));
                default -> throw new RastaPanic("rustLibrary: unknown status " + status);
            };
        }
    }

    private void writeArgument(Arena arena, MemorySegment slot, Object arg) {
        if (arg == RastaValues.UNIT || arg == null) {
            writeSlot(slot, TAG_UNIT, 0, 0, 0);
            return;
        }
        if (arg instanceof Long l) {
            writeSlot(slot, TAG_INT, 0, l, 0);
            return;
        }
        if (arg instanceof Double d) {
            writeSlot(slot, TAG_FLOAT, 0, Double.doubleToRawLongBits(d), 0);
            return;
        }
        if (arg instanceof Boolean b) {
            writeSlot(slot, TAG_BOOL, 0, b ? 1 : 0, 0);
            return;
        }
        if (arg instanceof String text) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            MemorySegment data = arena.allocate(Math.max(1, bytes.length), 1);
            MemorySegment.copy(bytes, 0, data, ValueLayout.JAVA_BYTE, 0, bytes.length);
            writeSlot(slot, TAG_TEXT, FLAG_BORROWED, data.address(), bytes.length);
            return;
        }
        if (arg instanceof RastaRustHandle rustHandle) {
            if (rustHandle.library() != this) {
                throw new RastaPanic("rustLibrary: handle belongs to another library");
            }
            if (rustHandle.isReleased()) {
                throw new RastaPanic("rustLibrary: use of released handle #" + rustHandle.id());
            }
            writeSlot(slot, TAG_HANDLE, 0, rustHandle.id(), 0);
            return;
        }
        throw new RastaPanic("rustLibrary: unsupported argument type "
                + RastaValues.typeName(arg) + " (" + RastaValues.display(arg) + ")");
    }

    private static void writeSlot(MemorySegment slot, int tag, int flags, long payload, long length) {
        slot.set(ValueLayout.JAVA_INT, OFFSET_TAG, tag);
        slot.set(ValueLayout.JAVA_INT, OFFSET_FLAGS, flags);
        slot.set(ValueLayout.JAVA_LONG, OFFSET_PAYLOAD, payload);
        slot.set(ValueLayout.JAVA_LONG, OFFSET_LENGTH, length);
    }

    private Object decode(int tag, int flags, long payload, long length, MemorySegment out) {
        Object value = switch (tag) {
            case TAG_UNIT -> RastaValues.UNIT;
            case TAG_INT -> payload;
            case TAG_FLOAT -> Double.longBitsToDouble(payload);
            case TAG_BOOL -> payload != 0;
            case TAG_TEXT -> readText(payload, length);
            case TAG_HANDLE -> new RastaRustHandle(this, payload);
            default -> {
                release(out);
                throw new RastaPanic("rustLibrary: unknown value tag " + tag);
            }
        };
        if (tag != TAG_HANDLE) {
            release(out);
        }
        return value;
    }

    private static String readText(long payload, long length) {
        if (payload == 0L || length == 0L) {
            return "";
        }
        if (length < 0 || length > Integer.MAX_VALUE) {
            throw new RastaPanic("rustLibrary: returned text is too large: " + length);
        }
        MemorySegment data = MemorySegment.ofAddress(payload).reinterpret(length);
        byte[] bytes = data.toArray(ValueLayout.JAVA_BYTE);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private String panicMessage(Object value) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof RastaErr err) {
            return RastaValues.display(err.value());
        }
        return RastaValues.display(value);
    }

    private void release(MemorySegment out) {
        if (releaseHandle == null) {
            return;
        }
        int flags = out.get(ValueLayout.JAVA_INT, OFFSET_FLAGS);
        if ((flags & FLAG_OWNED) == 0) {
            return;
        }
        try {
            releaseHandle.invokeWithArguments(out);
        } catch (Throwable ignored) {
            // The result is already decoded; a release failure must not mask it.
        }
    }

    private static String messageOf(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    public static Path resolvePath(String rawPath) {
        Path requested = Path.of(rawPath);
        List<Path> candidates = new ArrayList<>();
        if (requested.isAbsolute()) {
            candidates.add(requested.normalize());
        } else {
            Path cwd = Path.of("").toAbsolutePath().normalize();
            for (Path cursor = cwd; cursor != null; cursor = cursor.getParent()) {
                candidates.add(cursor.resolve(requested).normalize());
            }
        }
        for (Path candidate : candidates) {
            Path found = resolveCandidate(candidate);
            if (found != null) {
                return found;
            }
        }
        throw new RastaPanic("rustLibrary: no cdylib found at " + rawPath
                + " (build the crate first, for example: jah build)");
    }

    private static Path resolveCandidate(Path candidate) {
        if (Files.isRegularFile(candidate)) {
            return candidate;
        }
        if (!Files.isDirectory(candidate)) {
            return null;
        }
        List<Path> directories = new ArrayList<>();
        directories.add(candidate.resolve("target").resolve("release"));
        directories.add(candidate.resolve("target").resolve("debug"));
        directories.add(candidate);
        for (Path directory : directories) {
            if (!Files.isDirectory(directory)) {
                continue;
            }
            try (Stream<Path> stream = Files.list(directory)) {
                List<Path> libraries = stream
                        .filter(Files::isRegularFile)
                        .filter(RastaRustLibrary::isSharedLibrary)
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
                if (!libraries.isEmpty()) {
                    return libraries.get(0).toAbsolutePath().normalize();
                }
            } catch (IOException ignored) {
                // Try the next directory.
            }
        }
        return null;
    }

    private static boolean isSharedLibrary(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".so") || name.endsWith(".dylib") || name.endsWith(".dll");
    }
}
