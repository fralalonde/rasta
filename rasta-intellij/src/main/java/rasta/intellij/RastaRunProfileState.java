package rasta.intellij;

import com.intellij.execution.DefaultExecutionResult;
import com.intellij.execution.ExecutionException;
import com.intellij.execution.ExecutionResult;
import com.intellij.execution.Executor;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.configurations.RunProfileState;
import com.intellij.execution.filters.TextConsoleBuilderFactory;
import com.intellij.execution.process.OSProcessHandler;
import com.intellij.execution.process.ProcessTerminatedListener;
import com.intellij.execution.runners.ProgramRunner;
import com.intellij.execution.ui.ConsoleView;
import com.intellij.openapi.project.Project;

final class RastaRunProfileState implements RunProfileState {
    private final Project project;
    private final RastaRunConfiguration configuration;

    RastaRunProfileState(Project project, RastaRunConfiguration configuration) {
        this.project = project;
        this.configuration = configuration;
    }

    @Override
    public ExecutionResult execute(Executor executor, ProgramRunner<?> runner) throws ExecutionException {
        if ("Debug".equals(executor.getId())) {
            // The platform DAP runner owns the debug session and launches `jah debug`.
            return null;
        }
        RastaSettings settings = RastaSettings.getInstance();
        String configured = settings == null ? "jah" : settings.getState().runCommand;
        String command = RastaCommands.resolve(project, configured);
        GeneralCommandLine line = new GeneralCommandLine(command, "run", configuration.getProgram())
                .withWorkDirectory(RastaCommands.workDir(project));
        OSProcessHandler handler = new OSProcessHandler(line);
        ConsoleView console = TextConsoleBuilderFactory.getInstance()
                .createBuilder(project).getConsole();
        console.attachToProcess(handler);
        ProcessTerminatedListener.attach(handler, project, "Rasta");
        handler.startNotify();
        return new DefaultExecutionResult(console, handler);
    }
}
