package rasta.lang;

import java.util.List;

/** Nominal struct type. Closed set of named fields with field type texts. */
public record RastaStructType(String name, List<String> fields, List<String> fieldTypes) {

    public RastaStructType {
        fields = List.copyOf(fields);
        fieldTypes = List.copyOf(fieldTypes);
        if (fields.size() != fieldTypes.size()) {
            throw new IllegalArgumentException("field names/types size mismatch for " + name);
        }
    }

    public boolean hasField(String field) {
        return fields.contains(field);
    }

    @Override
    public String toString() {
        return "struct " + name;
    }
}
