package rasta.intellij;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspServerSupportProvider;

@SuppressWarnings("deprecation") // LSP provider API deprecated in 2026.2; shared with 2024.3+.
public final class RastaLspSupportProvider implements LspServerSupportProvider {
    @Override
    public void fileOpened(Project project, VirtualFile file, LspServerStarter starter) {
        if (!"rasta".equalsIgnoreCase(file.getExtension())) {
            return;
        }
        VirtualFile root = ProjectUtil.guessProjectDir(project);
        if (root == null) {
            starter.ensureServerStarted(new RastaLspServerDescriptor(project, "Rasta"));
        } else {
            starter.ensureServerStarted(new RastaLspServerDescriptor(project, "Rasta", root));
        }
    }
}
