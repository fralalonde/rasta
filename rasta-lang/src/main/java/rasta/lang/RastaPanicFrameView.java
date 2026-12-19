package rasta.lang;

import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.TruffleObject;
import com.oracle.truffle.api.interop.UnknownIdentifierException;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.List;

/** Read-only interop view of one captured call frame. */
@ExportLibrary(InteropLibrary.class)
public final class RastaPanicFrameView implements TruffleObject {

    private final RastaStackFrame frame;
    private static final List<String> KEYS = List.of(
            "function", "location", "source", "line", "column", "locals");

    public RastaPanicFrameView(RastaStackFrame frame) {
        this.frame = frame;
    }

    @ExportMessage
    public boolean hasMembers() {
        return true;
    }

    @ExportMessage
    public Object getMembers(boolean includeInternal) {
        return new RastaPanicKeys(KEYS);
    }

    @ExportMessage
    public boolean isMemberReadable(String member) {
        return KEYS.contains(member);
    }

    @ExportMessage
    public Object readMember(String member) throws UnknownIdentifierException {
        return switch (member) {
            case "function" -> frame.function();
            case "location" -> frame.location() == null
                    ? RastaValues.UNIT : frame.location().format();
            case "source" -> frame.location() == null || frame.location().source() == null
                    ? RastaValues.UNIT : frame.location().source();
            case "line" -> frame.location() == null
                    ? RastaValues.UNIT : (long) frame.location().line();
            case "column" -> frame.location() == null
                    ? RastaValues.UNIT : (long) frame.location().column();
            case "locals" -> new RastaPanicLocals(frame.locals());
            default -> throw UnknownIdentifierException.create(member);
        };
    }
}
