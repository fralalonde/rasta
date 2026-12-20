package rasta.intellij;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.ExecutionResult;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.project.Project;
import com.intellij.platform.dap.DapBreakpointsDescription;
import com.intellij.platform.dap.DebugAdapterDescriptor;
import com.intellij.platform.dap.connection.CommandLineDebugAdapterHandle;
import com.intellij.platform.dap.connection.DebugAdapterHandle;
import kotlin.coroutines.Continuation;

public final class RastaDebugAdapterDescriptor extends DebugAdapterDescriptor<RastaDebugAdapterId> {
    private final Project project;
    private final RastaDebugAdapterId id;

    public RastaDebugAdapterDescriptor(Project project, RastaDebugAdapterId id) {
        this.project = project;
        this.id = id;
    }

    @Override
    public RastaDebugAdapterId getId() {
        return id;
    }

    @Override
    public Object launchDebugAdapter(ExecutionEnvironment environment, ExecutionResult result,
            String sessionId, Continuation<? super DebugAdapterHandle> continuation)
            throws ExecutionException {
        RastaSettings settings = RastaSettings.getInstance();
        String configured = settings == null ? "jah" : settings.getState().debugCommand;
        String command = RastaCommands.resolve(project, configured);
        GeneralCommandLine line = new GeneralCommandLine(command, "debug");
        line.withWorkDirectory(RastaCommands.workDir(project));
        return new CommandLineDebugAdapterHandle(line);
    }

    @Override
    public DapBreakpointsDescription getBreakpointsDescription() {
        return new DapBreakpointsDescription(
                RastaLineBreakpointType.class,
                RastaExceptionBreakpointType.class);
    }
}
