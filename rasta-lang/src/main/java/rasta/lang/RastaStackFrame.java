package rasta.lang;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** One inspectable runtime call frame captured for tooling and panic diagnostics. */
public record RastaStackFrame(String function, RastaSourceLocation location,
        Map<String, Object> locals) {

    public RastaStackFrame {
        Map<String, Object> copy = new LinkedHashMap<>();
        if (locals != null) {
            copy.putAll(locals);
        }
        locals = Collections.unmodifiableMap(copy);
    }

    public RastaStackFrame withLocation(RastaSourceLocation updated) {
        return new RastaStackFrame(function, updated, locals);
    }
}
