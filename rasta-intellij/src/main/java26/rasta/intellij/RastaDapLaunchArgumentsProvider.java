package rasta.intellij;

import com.intellij.execution.configurations.RunProfile;
import com.intellij.openapi.project.Project;
import com.intellij.platform.dap.DapLaunchArgumentsProvider;
import com.intellij.platform.dap.DapStartRequest;
import com.intellij.platform.dap.LaunchRequestArguments;

/** IntelliJ 2026.2+ DAP asks registered providers for launch arguments. */
public final class RastaDapLaunchArgumentsProvider implements DapLaunchArgumentsProvider {
    @Override
    public boolean isApplicable(String executorId, RunProfile profile) {
        return ("Debug".equals(executorId) || "Run".equals(executorId))
                && profile instanceof RastaRunConfiguration;
    }

    @Override
    public LaunchRequestArguments getLaunchArguments(Project project, RunProfile profile) {
        RastaRunConfiguration configuration = (RastaRunConfiguration) profile;
        return new LaunchRequestArguments(
                RastaDebugAdapterId.INSTANCE,
                DapStartRequest.Launch,
                configuration.launchArguments());
    }
}
