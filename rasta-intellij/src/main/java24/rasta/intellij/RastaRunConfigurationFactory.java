package rasta.intellij;

import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.ConfigurationType;
import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.openapi.project.Project;

public final class RastaRunConfigurationFactory extends ConfigurationFactory {
    public RastaRunConfigurationFactory(ConfigurationType type) {
        super(type);
    }

    @Override
    public String getId() {
        return "Rasta";
    }

    @Override
    public RunConfiguration createTemplateConfiguration(Project project) {
        return new RastaRunConfiguration24(project, this, "Rasta");
    }
}
