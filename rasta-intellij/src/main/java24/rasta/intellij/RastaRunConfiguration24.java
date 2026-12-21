package rasta.intellij;

import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.openapi.project.Project;
import com.intellij.platform.dap.DapLaunchArgumentsProvider;
import com.intellij.platform.dap.DapStartRequest;
import com.intellij.platform.dap.DebugAdapterId;
import java.util.Map;

/** IntelliJ 2024.3 DAP attaches launch arguments through the run configuration itself. */
public final class RastaRunConfiguration24 extends RastaRunConfiguration
        implements DapLaunchArgumentsProvider {
    private static final long serialVersionUID = 1L;
    public RastaRunConfiguration24(Project project, ConfigurationFactory factory, String name) {
        super(project, factory, name);
    }

    @Override
    public DebugAdapterId getAdapterId() {
        return RastaDebugAdapterId.INSTANCE;
    }

    @Override
    public DapStartRequest getRequest() {
        return DapStartRequest.Launch;
    }

    @Override
    public Map<String, Object> arguments() {
        return launchArguments();
    }
}
