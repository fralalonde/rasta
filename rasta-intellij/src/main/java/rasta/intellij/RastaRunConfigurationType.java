package rasta.intellij;

import com.intellij.execution.configurations.ConfigurationTypeBase;

public final class RastaRunConfigurationType extends ConfigurationTypeBase {
    public RastaRunConfigurationType() {
        super("RastaConfigurationType", "Rasta",
                "Run or debug a Rasta source file", RastaIcons.FILE);
        addFactory(new RastaRunConfigurationFactory(this));
    }
}
