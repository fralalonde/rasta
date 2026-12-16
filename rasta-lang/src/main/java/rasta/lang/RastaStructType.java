package rasta.lang;

import java.util.List;

/** Nominal struct type. Closed set of named fields. No inheritance. */
public record RastaStructType(String name, List<String> fields) {

    public RastaStructType {
        fields = List.copyOf(fields);
    }

    public boolean hasField(String field) {
        return fields.contains(field);
    }

    @Override
    public String toString() {
        return "struct " + name;
    }
}
