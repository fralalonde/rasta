package rasta.intellij;

import com.intellij.openapi.project.Project;
import com.intellij.platform.dap.DebugAdapterDescriptor;
import com.intellij.platform.dap.DebugAdapterSupportProvider;

public final class RastaDapSupportProvider
        implements DebugAdapterSupportProvider<RastaDebugAdapterId> {
    @Override
    public RastaDebugAdapterId getAdapterId() {
        return RastaDebugAdapterId.INSTANCE;
    }

    @Override
    public DebugAdapterDescriptor<RastaDebugAdapterId> createDebugAdapterDescriptor(Project project) {
        return new RastaDebugAdapterDescriptor(project, RastaDebugAdapterId.INSTANCE);
    }
}
