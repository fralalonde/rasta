package rasta.lang;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable struct value. Field names and order come from its type. */
public final class RastaStructValue {

    private final RastaStructType type;
    private final Map<String, Object> fields;

    public RastaStructValue(RastaStructType type, Map<String, Object> fields) {
        this.type = type;
        Map<String, Object> ordered = new LinkedHashMap<>();
        for (String field : type.fields()) {
            ordered.put(field, fields.get(field));
        }
        this.fields = Collections.unmodifiableMap(ordered);
    }

    public RastaStructType type() {
        return type;
    }

    public boolean hasField(String field) {
        return fields.containsKey(field);
    }

    public Object get(String field) {
        return fields.get(field);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof RastaStructValue that)) {
            return false;
        }
        return type.equals(that.type) && fields.equals(that.fields);
    }

    @Override
    public int hashCode() {
        return 31 * type.hashCode() + fields.hashCode();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(type.name()).append(" {");
        boolean first = true;
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(' ').append(entry.getKey()).append(": ")
                    .append(RastaValues.display(entry.getValue()));
        }
        return sb.append(" }").toString();
    }
}
