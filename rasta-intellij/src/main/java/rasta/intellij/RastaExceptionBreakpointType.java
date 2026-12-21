package rasta.intellij;

import com.intellij.xdebugger.breakpoints.XBreakpoint;
import com.intellij.xdebugger.breakpoints.XBreakpointType;

public final class RastaExceptionBreakpointType
        extends XBreakpointType<XBreakpoint<RastaBreakpointProperties>, RastaBreakpointProperties> {
    public RastaExceptionBreakpointType() {
        super("rasta-exception", "Rasta Exception Breakpoint");
    }

    @Override
    public RastaBreakpointProperties createProperties() {
        return new RastaBreakpointProperties();
    }

    @Override
    public String getDisplayText(XBreakpoint<RastaBreakpointProperties> breakpoint) {
        return "Rasta panic/Err filter";
    }
}
