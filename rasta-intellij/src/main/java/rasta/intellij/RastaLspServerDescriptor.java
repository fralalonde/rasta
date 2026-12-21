package rasta.intellij;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.platform.lsp.api.LspServerDescriptor;
import com.intellij.platform.lsp.api.customization.LspSemanticTokensSupport;

@SuppressWarnings("deprecation") // Descriptor API deprecated in 2026.2; shared with 2024.3+.
public final class RastaLspServerDescriptor extends LspServerDescriptor {
    public RastaLspServerDescriptor(Project project, String presentableName, VirtualFile... roots) {
        super(project, presentableName, roots);
    }

    @Override
    public boolean isSupportedFile(VirtualFile file) {
        return "rasta".equalsIgnoreCase(file.getExtension());
    }

    @Override
    public String getLanguageId(VirtualFile file) {
        return "rasta";
    }

    @Override
    public GeneralCommandLine createCommandLine() throws ExecutionException {
        RastaSettings settings = RastaSettings.getInstance();
        String configured = settings == null ? "jah" : settings.getState().jahCommand;
        String command = RastaCommands.resolve(getProject(), configured);
        GeneralCommandLine line = new GeneralCommandLine(command, "serve");
        line.withWorkDirectory(RastaCommands.workDir(getProject()));
        return line;
    }

    @Override
    public LspSemanticTokensSupport getLspSemanticTokensSupport() {
        return new RastaSemanticTokensSupport();
    }
}
