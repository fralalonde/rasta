package rasta.intellij;

import com.intellij.xdebugger.breakpoints.XBreakpoint;
import com.intellij.xdebugger.breakpoints.XBreakpointProperties;
import com.intellij.xdebugger.breakpoints.XBreakpointType;

public final class RastaExceptionBreakpointType
        extends XBreakpointType<XBreakpoint<XBreakpointProperties>, XBreakpointProperties> {
    public RastaExceptionBreakpointType() {
        super("rasta-exception", "Rasta Exception Breakpoint");
    }

    @Override
    public XBreakpointProperties createProperties() {
        return new RastaBreakpointProperties();
    }

    @Override
    public String getDisplayText(XBreakpoint<XBreakpointProperties> breakpoint) {
        return "Rasta panic/Err filter";
    }
}
