package rasta.lang;

import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.InvalidArrayIndexException;
import com.oracle.truffle.api.interop.TruffleObject;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.List;

/** Read-only interop array of member names for panic metadata. */
@ExportLibrary(InteropLibrary.class)
public final class RastaPanicKeys implements TruffleObject {

    private final List<String> keys;

    public RastaPanicKeys(List<String> keys) {
        this.keys = List.copyOf(keys);
    }

    @ExportMessage
    public boolean hasArrayElements() {
        return true;
    }

    @ExportMessage
    public long getArraySize() {
        return keys.size();
    }

    @ExportMessage
    public boolean isArrayElementReadable(long index) {
        return index >= 0 && index < keys.size();
    }

    @ExportMessage
    public Object readArrayElement(long index) throws InvalidArrayIndexException {
        if (index < 0 || index >= keys.size()) {
            throw InvalidArrayIndexException.create(index);
        }
        return keys.get((int) index);
    }
}
