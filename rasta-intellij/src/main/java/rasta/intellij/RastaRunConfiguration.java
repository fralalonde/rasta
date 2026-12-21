package rasta.intellij;

import com.intellij.execution.Executor;
import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.RunConfigurationBase;
import com.intellij.execution.configurations.RunConfigurationOptions;
import com.intellij.execution.configurations.RunProfileState;
import com.intellij.execution.configurations.RuntimeConfigurationException;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.options.SettingsEditor;
import com.intellij.openapi.project.Project;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jdom.Element;

public class RastaRunConfiguration extends RunConfigurationBase<Element> {
    private static final long serialVersionUID = 1L;

    private String program = "";
    private boolean stopOnEntry = true;
    private boolean stopOnPanic = true;
    private boolean stopOnErr = false;

    public RastaRunConfiguration(Project project, ConfigurationFactory factory, String name) {
        super(project, factory, name);
        RastaSettings settings = RastaSettings.getInstance();
        if (settings != null) {
            RastaSettings.SettingsState state = settings.getState();
            stopOnEntry = state.stopOnEntry;
            stopOnPanic = state.stopOnPanic;
            stopOnErr = state.stopOnErr;
        }
    }

    public String getProgram() {
        return program;
    }

    public void setProgram(String program) {
        this.program = program == null ? "" : program;
    }

    public boolean isStopOnEntry() {
        return stopOnEntry;
    }

    public void setStopOnEntry(boolean stopOnEntry) {
        this.stopOnEntry = stopOnEntry;
    }

    public boolean isStopOnPanic() {
        return stopOnPanic;
    }

    public void setStopOnPanic(boolean stopOnPanic) {
        this.stopOnPanic = stopOnPanic;
    }

    public boolean isStopOnErr() {
        return stopOnErr;
    }

    public void setStopOnErr(boolean stopOnErr) {
        this.stopOnErr = stopOnErr;
    }

    private String resolvedProgram() {
        if (program == null || program.isBlank()) {
            return "";
        }
        Path path = Path.of(program);
        if (!path.isAbsolute()) {
            path = Path.of(RastaCommands.workDir(getProject())).resolve(path);
        }
        return path.normalize().toString();
    }

    @Override
    public RunProfileState getState(Executor executor, ExecutionEnvironment environment) {
        return new RastaRunProfileState(getProject(), this);
    }

    @Override
    public void checkConfiguration() throws RuntimeConfigurationException {
        String resolved = resolvedProgram();
        if (resolved.isEmpty()) {
            throw new RuntimeConfigurationException("Select a .rasta file to run or debug.");
        }
        if (!Files.isRegularFile(Path.of(resolved))) {
            throw new RuntimeConfigurationException("Rasta file does not exist: " + resolved);
        }
    }

    @Override
    public SettingsEditor<? extends RastaRunConfiguration> getConfigurationEditor() {
        return new RastaRunConfigurationEditor();
    }

    @Override
    protected Class<? extends RunConfigurationOptions> getOptionsClass() {
        return RunConfigurationOptions.class;
    }

    @Override
    public Element getState() {
        Element element = new Element("RastaConfiguration");
        writeInto(element);
        return element;
    }

    @Override
    public void loadState(Element element) {
        if (element == null) {
            return;
        }
        program = element.getAttributeValue("program", "");
        stopOnEntry = booleanAttribute(element, "stopOnEntry", true);
        stopOnPanic = booleanAttribute(element, "stopOnPanic", true);
        stopOnErr = booleanAttribute(element, "stopOnErr", false);
    }

    @Override
    public void readExternal(Element element) {
        loadState(element);
    }

    @Override
    public void writeExternal(Element element) {
        writeInto(element);
    }

    private void writeInto(Element element) {
        element.setAttribute("program", program == null ? "" : program);
        element.setAttribute("stopOnEntry", Boolean.toString(stopOnEntry));
        element.setAttribute("stopOnPanic", Boolean.toString(stopOnPanic));
        element.setAttribute("stopOnErr", Boolean.toString(stopOnErr));
    }

    private static boolean booleanAttribute(Element element, String name, boolean fallback) {
        String value = element.getAttributeValue(name);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    /** Launch arguments consumed by the version-specific DAP launch provider. */
    public Map<String, Object> launchArguments() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("program", resolvedProgram());
        arguments.put("stopOnEntry", stopOnEntry);
        arguments.put("stopOnPanic", stopOnPanic);
        arguments.put("stopOnErr", stopOnErr);
        return arguments;
    }
}
