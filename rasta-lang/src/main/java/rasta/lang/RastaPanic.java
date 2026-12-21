package rasta.lang;

import com.oracle.truffle.api.exception.AbstractTruffleException;
import com.oracle.truffle.api.interop.InteropLibrary;
import com.oracle.truffle.api.interop.UnknownIdentifierException;
import com.oracle.truffle.api.library.ExportLibrary;
import com.oracle.truffle.api.library.ExportMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import rasta.lang.debug.RastaDebugger;

/**
 * A panic. Rasta errors are values ({@code Err}); defects and unchecked host
 * throwables go here and unwind to the current thread/dread's default handler.
 * Tooling can inspect the structured location, call frames, and frame locals.
 */
@ExportLibrary(InteropLibrary.class)
public class RastaPanic extends AbstractTruffleException {
    private static final long serialVersionUID = 1L;


    private static final List<String> MEMBERS = List.of(
            "reason", "location", "source", "line", "column", "stack_trace", "frames");

    private final String reason;
    private transient RastaSourceLocation location;
    private final transient List<RastaStackFrame> frames;

    public RastaPanic(String message) {
        this(message, null);
    }

    @SuppressWarnings("this-escape") // Debugger capture deliberately observes this panic at construction.
    public RastaPanic(String message, RastaSourceLocation location) {
        super(message);
        this.reason = message;
        this.location = location;
        this.frames = new ArrayList<>(RastaCallStack.capture(location));
        if (location != null) {
            RastaDebugger.panic(this);
        }
    }

    public static RastaPanic at(String message, RastaSourceLocation location) {
        return new RastaPanic(message, location);
    }

    public String reason() {
        return reason;
    }

    public RastaSourceLocation location() {
        return location;
    }

    /** Frames are innermost-first; the first frame carries the panic site. */
    public List<RastaStackFrame> frames() {
        return Collections.unmodifiableList(frames);
    }

    /** Fill a missing panic-site location after a builtin/host boundary observes it. */
    public void attachLocation(RastaSourceLocation candidate) {
        if (candidate == null || location != null) {
            return;
        }
        location = candidate;
        if (!frames.isEmpty() && frames.get(0).location() == null) {
            frames.set(0, frames.get(0).withLocation(candidate));
        }
        RastaDebugger.panic(this);
    }

    public String stackTraceText() {
        StringBuilder sb = new StringBuilder(reason);
        for (RastaStackFrame frame : frames) {
            sb.append("\n  at ").append(frame.function());
            RastaSourceLocation frameLocation = frame.location();
            if (frameLocation != null) {
                sb.append(" (").append(frameLocation.format()).append(')');
            }
        }
        return sb.toString();
    }

    @Override
    public String getMessage() {
        return stackTraceText();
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
        return MEMBERS.contains(member);
    }

    @ExportMessage
    public Object readMember(String member) throws UnknownIdentifierException {
        return switch (member) {
            case "reason" -> reason;
            case "location" -> location == null ? RastaValues.UNIT : location.format();
            case "source" -> location == null || location.source() == null
                    ? RastaValues.UNIT : location.source();
            case "line" -> location == null ? RastaValues.UNIT : (long) location.line();
            case "column" -> location == null ? RastaValues.UNIT : (long) location.column();
            case "stack_trace" -> stackTraceText();
            case "frames" -> new RastaPanicFrames(frames);
            default -> throw UnknownIdentifierException.create(member);
        };
    }
}
