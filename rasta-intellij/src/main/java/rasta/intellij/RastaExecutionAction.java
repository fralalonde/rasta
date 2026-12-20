package rasta.intellij;

import com.intellij.execution.Executor;
import com.intellij.execution.ExecutorRegistry;
import com.intellij.execution.ProgramRunnerUtil;
import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.ConfigurationTypeUtil;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;

abstract class RastaExecutionAction extends AnAction {
    private final String executorId;

    RastaExecutionAction(String text, String description, String executorId) {
        super(text, description, RastaIcons.FILE);
        this.executorId = executorId;
    }

    @Override
    public void update(AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        boolean available = project != null && file != null
                && "rasta".equalsIgnoreCase(file.getExtension());
        event.getPresentation().setEnabledAndVisible(available);
    }

    @Override
    public void actionPerformed(AnActionEvent event) {
        Project project = event.getProject();
        VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
        if (project == null || file == null || !"rasta".equalsIgnoreCase(file.getExtension())) {
            return;
        }
        FileDocumentManager.getInstance().saveAllDocuments();
        RastaRunConfigurationType type =
                ConfigurationTypeUtil.findConfigurationType(RastaRunConfigurationType.class);
        if (type == null || type.getConfigurationFactories().length == 0) {
            return;
        }
        ConfigurationFactory factory = type.getConfigurationFactories()[0];
        RunManager manager = RunManager.getInstance(project);
        String name = "Rasta " + file.getNameWithoutExtension();
        RunnerAndConfigurationSettings settings = manager.createConfiguration(name, factory);
        RastaRunConfiguration configuration = (RastaRunConfiguration) settings.getConfiguration();
        configuration.setProgram(file.getPath());
        configuration.setName(name);
        settings.setTemporary(true);
        manager.addConfiguration(settings);
        manager.setSelectedConfiguration(settings);
        Executor executor = ExecutorRegistry.getInstance().getExecutorById(executorId);
        if (executor != null) {
            ProgramRunnerUtil.executeConfiguration(settings, executor);
        }
    }
}
