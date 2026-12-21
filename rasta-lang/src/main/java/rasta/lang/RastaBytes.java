package rasta.lang;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

/** Immutable byte sequence with Rust-style slice operations and binary readers. */
public final class RastaBytes implements RastaHostObject {

    private final byte[] data;

    public RastaBytes(byte[] data) {
        this.data = data == null ? new byte[0] : Arrays.copyOf(data, data.length);
    }

    public byte[] raw() {
        return data;
    }

    public int length() {
        return data.length;
    }

    public static RastaBytes fromText(String text) {
        return new RastaBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    public static RastaBytes empty() {
        return new RastaBytes(new byte[0]);
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "length" -> (long) data.length;
            case "isEmpty" -> RastaHost.method("isEmpty", 0, args -> data.length == 0);
            case "get" -> RastaHost.method("get", 1, args -> (long) get(at(args, 0, "get")));
            case "slice" -> RastaHost.method("slice", 2, args -> {
                int start = at(args, 0, "slice");
                int end = at(args, 1, "slice");
                if (start < 0 || end < start || end > data.length) {
                    throw new RastaPanic("Bytes.slice wants 0 <= start <= end <= " + data.length
                            + ", got " + start + ".." + end);
                }
                return new RastaBytes(Arrays.copyOfRange(data, start, end));
            });
            case "concat" -> RastaHost.method("concat", 1,
                    args -> concat(RastaHost.bytes(args, 0, "concat")));
            case "startsWith" -> RastaHost.method("startsWith", 1,
                    args -> startsWith(RastaHost.bytes(args, 0, "startsWith")));
            case "endsWith" -> RastaHost.method("endsWith", 1,
                    args -> endsWith(RastaHost.bytes(args, 0, "endsWith")));
            case "contains" -> RastaHost.method("contains", 1,
                    args -> indexOf(RastaHost.bytes(args, 0, "contains")) >= 0);
            case "indexOf" -> RastaHost.method("indexOf", 1,
                    args -> (long) indexOf(RastaHost.bytes(args, 0, "indexOf")));
            case "lastIndexOf" -> RastaHost.method("lastIndexOf", 1,
                    args -> (long) lastIndexOf(RastaHost.bytes(args, 0, "lastIndexOf")));
            case "toHex" -> RastaHost.method("toHex", 0,
                    args -> HexFormat.of().formatHex(data));
            case "toText" -> RastaHost.method("toText", 0, args -> decodeStrict());
            case "toTextLossy" -> RastaHost.method("toTextLossy", 0,
                    args -> new String(data, StandardCharsets.UTF_8));
            case "reader" -> RastaHost.method("reader", 0,
                    args -> RastaReader.bytes(new RastaBytes(data)));
            case "writeTo" -> RastaHost.method("writeTo", 1, args -> {
                RastaWriter writer = RastaHost.writer(args, 0, "writeTo");
                return writer.writeBytes(new RastaBytes(data));
            });
            case "readU16Le" -> RastaHost.method("readU16Le", 1, args -> {
                int offset = at(args, 0, "readU16Le");
                requireRange(offset, 2, "readU16Le");
                return (long) ((data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8));
            });
            case "readU32Le" -> RastaHost.method("readU32Le", 1, args -> {
                int offset = at(args, 0, "readU32Le");
                requireRange(offset, 4, "readU32Le");
                return (long) ((data[offset] & 0xff)
                        | ((data[offset + 1] & 0xff) << 8)
                        | ((data[offset + 2] & 0xff) << 16)
                        | ((data[offset + 3] & 0xff) << 24));
            });
            case "readU64Le" -> RastaHost.method("readU64Le", 1, args -> {
                int offset = at(args, 0, "readU64Le");
                requireRange(offset, 8, "readU64Le");
                long value = 0;
                for (int i = 7; i >= 0; i--) {
                    value = (value << 8) | (data[offset + i] & 0xffL);
                }
                return value;
            });
            default -> null;
        };
    }

    private static int at(Object[] args, int index, String method) {
        long value = RastaHost.integer(args, index, method);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new RastaPanic(method + ": index out of range: " + value);
        }
        return (int) value;
    }

    private int get(int index) {
        if (index < 0 || index >= data.length) {
            throw new RastaPanic("Bytes index out of bounds: " + index + " (length "
                    + data.length + ")");
        }
        return data[index] & 0xff;
    }

    private void requireRange(int offset, int width, String method) {
        if (offset < 0 || offset + width > data.length) {
            throw new RastaPanic(method + ": need " + width + " bytes at " + offset
                    + " (length " + data.length + ")");
        }
    }

    private RastaBytes concat(RastaBytes other) {
        byte[] joined = new byte[data.length + other.data.length];
        System.arraycopy(data, 0, joined, 0, data.length);
        System.arraycopy(other.data, 0, joined, data.length, other.data.length);
        return new RastaBytes(joined);
    }

    private boolean startsWith(RastaBytes prefix) {
        if (prefix.data.length > data.length) {
            return false;
        }
        for (int i = 0; i < prefix.data.length; i++) {
            if (data[i] != prefix.data[i]) {
                return false;
            }
        }
        return true;
    }

    private boolean endsWith(RastaBytes suffix) {
        if (suffix.data.length > data.length) {
            return false;
        }
        int offset = data.length - suffix.data.length;
        for (int i = 0; i < suffix.data.length; i++) {
            if (data[offset + i] != suffix.data[i]) {
                return false;
            }
        }
        return true;
    }

    private int indexOf(RastaBytes needle) {
        if (needle.data.length == 0) {
            return 0;
        }
        outer:
        for (int i = 0; i + needle.data.length <= data.length; i++) {
            for (int j = 0; j < needle.data.length; j++) {
                if (data[i + j] != needle.data[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private int lastIndexOf(RastaBytes needle) {
        if (needle.data.length == 0) {
            return data.length;
        }
        outer:
        for (int i = data.length - needle.data.length; i >= 0; i--) {
            for (int j = 0; j < needle.data.length; j++) {
                if (data[i + j] != needle.data[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private Object decodeStrict() {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data))
                    .toString();
            return text;
        } catch (CharacterCodingException e) {
            return new RastaErr("invalid UTF-8: " + e.getMessage());
        }
    }

    public static RastaBytes parseHex(String text) {
        String clean = text.replaceAll("\\s+", "");
        if ((clean.length() & 1) != 0) {
            return null;
        }
        try {
            return new RastaBytes(HexFormat.of().parseHex(clean));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RastaBytes bytes && Arrays.equals(data, bytes.data);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(data);
    }

    @Override
    public String toString() {
        return "b\"" + HexFormat.of().formatHex(data) + "\"";
    }
}
