package rasta.lang;

import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.TruffleObject;
import com.oracle.truffle.api.interop.UnknownIdentifierException;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only interop members for captured frame locals. */
@ExportLibrary(InteropLibrary.class)
public final class RastaPanicLocals implements TruffleObject {

    private final Map<String, Object> locals;
    private final List<String> keys;

    public RastaPanicLocals(Map<String, Object> locals) {
        LinkedHashMap<String, Object> copy = new LinkedHashMap<>(locals);
        this.locals = Collections.unmodifiableMap(copy);
        this.keys = new ArrayList<>(copy.keySet());
    }

    @ExportMessage
    public boolean hasMembers() {
        return true;
    }

    @ExportMessage
    public Object getMembers(boolean includeInternal) {
        return new RastaPanicKeys(keys);
    }

    @ExportMessage
    public boolean isMemberReadable(String member) {
        return locals.containsKey(member);
    }

    @ExportMessage
    public Object readMember(String member) throws UnknownIdentifierException {
        if (!locals.containsKey(member)) {
            throw UnknownIdentifierException.create(member);
        }
        Object value = locals.get(member);
        if (value == null) {
            return RastaValues.UNIT;
        }
        if (value instanceof Long || value instanceof Double || value instanceof Boolean
                || value instanceof String || value instanceof TruffleObject) {
            return value;
        }
        return RastaValues.display(value);
    }
}
