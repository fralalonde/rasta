package rasta.lang;

import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.InvalidArrayIndexException;
import com.oracle.truffle.api.interop.TruffleObject;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.ArrayList;
import java.util.List;

/** Read-only interop array of captured call frames. */
@ExportLibrary(InteropLibrary.class)
public final class RastaPanicFrames implements TruffleObject {

    private final List<RastaStackFrame> frames;

    public RastaPanicFrames(List<RastaStackFrame> frames) {
        this.frames = List.copyOf(frames);
    }

    @ExportMessage
    public boolean hasArrayElements() {
        return true;
    }

    @ExportMessage
    public long getArraySize() {
        return frames.size();
    }

    @ExportMessage
    public boolean isArrayElementReadable(long index) {
        return index >= 0 && index < frames.size();
    }

    @ExportMessage
    public Object readArrayElement(long index) throws InvalidArrayIndexException {
        if (index < 0 || index >= frames.size()) {
            throw InvalidArrayIndexException.create(index);
        }
        return new RastaPanicFrameView(frames.get((int) index));
    }
}
