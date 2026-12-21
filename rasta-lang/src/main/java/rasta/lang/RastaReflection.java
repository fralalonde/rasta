package rasta.lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime reflection record. Produced by {@code value.reflect()}. Same metadata feeds
 * compile-time reflection for compiler plugins later.
 */
public record RastaReflection(
        String kind,
        String name,
        int arity,
        List<String> fieldNames,
        List<String> fieldTypes,
        List<String> variantNames,
        List<Integer> variantArities,
        List<List<String>> variantTypes) {

    public RastaReflection {
        fieldNames = List.copyOf(fieldNames);
        fieldTypes = List.copyOf(fieldTypes);
        variantNames = List.copyOf(variantNames);
        variantArities = List.copyOf(variantArities);
        List<List<String>> copied = new ArrayList<>(variantTypes.size());
        for (List<String> payloadTypes : variantTypes) {
            copied.add(List.copyOf(payloadTypes));
        }
        variantTypes = List.copyOf(copied);
    }

    public static RastaReflection simple(String kind, String name) {
        return new RastaReflection(kind, name, 0,
                List.of(), List.of(), List.of(), List.of(), List.of());
    }

    public static RastaReflection of(Object value) {
        if (value == RastaValues.UNIT) {
            return simple("unit", "()");
        }
        if (value instanceof Long) {
            return simple("int", "Int");
        }
        if (value instanceof Double) {
            return simple("float", "Float");
        }
        if (value instanceof Boolean) {
            return simple("bool", "Bool");
        }
        if (value instanceof String) {
            return simple("text", "Text");
        }
        if (value instanceof RastaErr) {
            return simple("err", "Err");
        }
        if (value instanceof RastaRef) {
            return simple("ref", "ref");
        }
        if (value instanceof RastaTuple) {
            return simple("tuple", "Tuple");
        }
        if (value instanceof RastaFunction fn) {
            return new RastaReflection("fn", fn.name(), fn.arity(),
                    List.of(), List.of(), List.of(), List.of(), List.of());
        }
        if (value instanceof RastaEnumValue e) {
            return enumReflection(e.type());
        }
        if (value instanceof RastaEnumType t) {
            return enumReflection(t);
        }
        if (value instanceof RastaStructValue s) {
            return structReflection(s.type());
        }
        if (value instanceof RastaStructType t) {
            return structReflection(t);
        }
        if (value instanceof RastaUnionValue u) {
            return unionReflection(u.type());
        }
        if (value instanceof RastaUnionType t) {
            return unionReflection(t);
        }
        if (value instanceof RastaReflection) {
            return simple("reflection", "Reflection");
        }
        if (value instanceof RastaJavaClass jc) {
            return simple("foreign", jc.type().getName());
        }
        if (value instanceof RastaJavaObject jo) {
            return simple("foreign", jo.target().getClass().getName());
        }
        if (value instanceof RastaJavaCallable callable) {
            return simple("foreign_fn", callable.name());
        }
        if (value instanceof RastaBytes) {
            return simple("bytes", "Bytes");
        }
        if (value instanceof RastaPath) {
            return simple("path", "Path");
        }
        if (value instanceof RastaReader) {
            return simple("reader", "Reader");
        }
        if (value instanceof RastaWriter) {
            return simple("writer", "Writer");
        }
        if (value instanceof RastaProcess) {
            return simple("process", "Process");
        }
        if (value instanceof RastaZipWriter) {
            return simple("zip_writer", "ZipWriter");
        }
        if (value instanceof RastaZipReader) {
            return simple("zip_reader", "ZipReader");
        }
        return simple("unknown", "Unknown");
    }

    private static RastaReflection enumReflection(RastaEnumType type) {
        return new RastaReflection("enum", type.name(), 0,
                List.of(), List.of(), type.variants(), List.of(), List.of());
    }

    private static RastaReflection structReflection(RastaStructType type) {
        return new RastaReflection("struct", type.name(), 0,
                type.fields(), type.fieldTypes(), List.of(), List.of(), List.of());
    }

    private static RastaReflection unionReflection(RastaUnionType type) {
        List<String> names = new ArrayList<>();
        List<Integer> arities = new ArrayList<>();
        List<List<String>> payloadTypes = new ArrayList<>();
        for (RastaUnionVariant variant : type.variants()) {
            names.add(variant.name());
            arities.add(variant.arity());
            payloadTypes.add(variant.payloadTypes());
        }
        return new RastaReflection("union", type.name(), 0,
                List.of(), List.of(), names, arities, payloadTypes);
    }
}
