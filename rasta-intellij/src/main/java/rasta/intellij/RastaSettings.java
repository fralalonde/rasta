package rasta.intellij;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;

@State(name = "RastaSettings", storages = @Storage("rasta.xml"))
public final class RastaSettings implements PersistentStateComponent<RastaSettings.SettingsState> {

    public static final class SettingsState {
        public String jahCommand = "jah";
        public String runCommand = "jah";
        public String debugCommand = "jah";
        public boolean stopOnEntry = true;
        public boolean stopOnPanic = true;
        public boolean stopOnErr = false;
    }

    private SettingsState state = new SettingsState();

    public static RastaSettings getInstance() {
        return ApplicationManager.getApplication().getService(RastaSettings.class);
    }

    @Override
    public SettingsState getState() {
        return state;
    }

    @Override
    public void loadState(SettingsState loaded) {
        if (loaded == null) {
            state = new SettingsState();
            return;
        }
        state.jahCommand = normalize(loaded.jahCommand, "jah");
        state.runCommand = normalize(loaded.runCommand, "jah");
        state.debugCommand = normalize(loaded.debugCommand, "jah");
        state.stopOnEntry = loaded.stopOnEntry;
        state.stopOnPanic = loaded.stopOnPanic;
        state.stopOnErr = loaded.stopOnErr;
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
