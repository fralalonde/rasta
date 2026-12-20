package rasta.intellij;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import org.jetbrains.annotations.Nls;

public final class RastaSettingsConfigurable implements Configurable {
    private JTextField jahCommand;
    private JTextField runCommand;
    private JTextField debugCommand;
    private JCheckBox stopOnEntry;
    private JCheckBox stopOnPanic;
    private JCheckBox stopOnErr;

    @Override
    public @Nls(capitalization = Nls.Capitalization.Title) String getDisplayName() {
        return "Rasta";
    }

    @Override
    public JComponent createComponent() {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        panel.add(new JLabel("Language server command (jah serve):"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        jahCommand = new JTextField(32);
        panel.add(jahCommand, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        panel.add(new JLabel("Run command (jah run):"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        runCommand = new JTextField(32);
        panel.add(runCommand, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        panel.add(new JLabel("Debug command (jah debug):"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        debugCommand = new JTextField(32);
        panel.add(debugCommand, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        stopOnEntry = new JCheckBox("Pause before the first statement (stopOnEntry)");
        panel.add(stopOnEntry, gbc);
        gbc.gridy++;
        stopOnPanic = new JCheckBox("Pause on panics and failed unwraps (stopOnPanic)");
        panel.add(stopOnPanic, gbc);
        gbc.gridy++;
        stopOnErr = new JCheckBox("Pause when an Err value is created (stopOnErr)");
        panel.add(stopOnErr, gbc);
        reset();
        return panel;
    }

    @Override
    public boolean isModified() {
        RastaSettings.SettingsState state = current();
        return jahCommand != null && (!jahCommand.getText().trim().equals(state.jahCommand)
                || !runCommand.getText().trim().equals(state.runCommand)
                || !debugCommand.getText().trim().equals(state.debugCommand)
                || stopOnEntry.isSelected() != state.stopOnEntry
                || stopOnPanic.isSelected() != state.stopOnPanic
                || stopOnErr.isSelected() != state.stopOnErr);
    }

    @Override
    public void apply() throws ConfigurationException {
        if (jahCommand == null) {
            return;
        }
        RastaSettings.SettingsState state = current();
        state.jahCommand = fallback(jahCommand.getText(), "jah");
        state.runCommand = fallback(runCommand.getText(), "jah");
        state.debugCommand = fallback(debugCommand.getText(), "jah");
        state.stopOnEntry = stopOnEntry.isSelected();
        state.stopOnPanic = stopOnPanic.isSelected();
        state.stopOnErr = stopOnErr.isSelected();
    }

    @Override
    public void reset() {
        if (jahCommand == null) {
            return;
        }
        RastaSettings.SettingsState state = current();
        jahCommand.setText(state.jahCommand);
        runCommand.setText(state.runCommand);
        debugCommand.setText(state.debugCommand);
        stopOnEntry.setSelected(state.stopOnEntry);
        stopOnPanic.setSelected(state.stopOnPanic);
        stopOnErr.setSelected(state.stopOnErr);
    }

    @Override
    public void disposeUIResources() {
        jahCommand = null;
        runCommand = null;
        debugCommand = null;
        stopOnEntry = null;
        stopOnPanic = null;
        stopOnErr = null;
    }

    private static RastaSettings.SettingsState current() {
        RastaSettings settings = RastaSettings.getInstance();
        return settings == null ? new RastaSettings.SettingsState() : settings.getState();
    }

    private static String fallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
