package rasta.lang;

import com.oracle.truffle.api.exception.AbstractTruffleException;
import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.UnknownIdentifierException;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.List;

/** Explicit script exit request raised by the {@code exit(code)} builtin. */
@ExportLibrary(InteropLibrary.class)
public final class RastaExit extends AbstractTruffleException {
    private static final long serialVersionUID = 1L;


    private static final List<String> MEMBERS = List.of("exitCode");

    private final int code;

    public RastaExit(int code) {
        super("exit " + code);
        this.code = code;
    }

    public int code() {
        return code;
    }

    @ExportMessage
    public boolean hasMembers() {
        return true;
    }

    @ExportMessage
    public Object getMembers(boolean includeInternal) {
        return new RastaPanicKeys(MEMBERS);
    }

    @ExportMessage
    public boolean isMemberReadable(String member) {
        return "exitCode".equals(member);
    }

    @ExportMessage
    public Object readMember(String member) throws UnknownIdentifierException {
        if ("exitCode".equals(member)) {
            return (long) code;
        }
        throw UnknownIdentifierException.create(member);
    }
}
