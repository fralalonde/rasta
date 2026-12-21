package rasta.intellij;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.xdebugger.breakpoints.XLineBreakpoint;
import com.intellij.xdebugger.breakpoints.XLineBreakpointType;
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider;

public final class RastaLineBreakpointType extends XLineBreakpointType<RastaBreakpointProperties> {
    public RastaLineBreakpointType() {
        super("rasta-line", "Rasta Line Breakpoint");
    }

    @Override
    public RastaBreakpointProperties createBreakpointProperties(VirtualFile file, int line) {
        return new RastaBreakpointProperties();
    }

    @Override
    public boolean canPutAt(VirtualFile file, int line, Project project) {
        return "rasta".equalsIgnoreCase(file.getExtension());
    }

    @Override
    @SuppressWarnings("removal") // Legacy overload kept for IntelliJ 2024.3 compatibility.
    public XDebuggerEditorsProvider getEditorsProvider() {
        return new RastaDebuggerEditorsProvider();
    }

    @Override
    public String getDisplayText(XLineBreakpoint<RastaBreakpointProperties> breakpoint) {
        return "Rasta breakpoint";
    }
}
