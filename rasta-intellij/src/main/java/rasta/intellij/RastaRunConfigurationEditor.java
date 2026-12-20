package rasta.intellij;

import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.options.SettingsEditor;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

public final class RastaRunConfigurationEditor extends SettingsEditor<RastaRunConfiguration> {
    private JTextField program;
    private JCheckBox stopOnEntry;
    private JCheckBox stopOnPanic;
    private JCheckBox stopOnErr;

    @Override
    protected void resetEditorFrom(RastaRunConfiguration configuration) {
        program.setText(configuration.getProgram());
        stopOnEntry.setSelected(configuration.isStopOnEntry());
        stopOnPanic.setSelected(configuration.isStopOnPanic());
        stopOnErr.setSelected(configuration.isStopOnErr());
    }

    @Override
    protected void applyEditorTo(RastaRunConfiguration configuration) throws ConfigurationException {
        configuration.setProgram(program.getText().trim());
        configuration.setStopOnEntry(stopOnEntry.isSelected());
        configuration.setStopOnPanic(stopOnPanic.isSelected());
        configuration.setStopOnErr(stopOnErr.isSelected());
    }

    @Override
    protected JComponent createEditor() {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        panel.add(new JLabel("Rasta file:"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        program = new JTextField(32);
        panel.add(program, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        stopOnEntry = new JCheckBox("Pause before the first statement (stopOnEntry)");
        panel.add(stopOnEntry, gbc);
        gbc.gridy++;
        stopOnPanic = new JCheckBox("Pause on panics and failed unwraps (stopOnPanic)");
        panel.add(stopOnPanic, gbc);
        gbc.gridy++;
        stopOnErr = new JCheckBox("Pause when an Err value is created (stopOnErr)");
        panel.add(stopOnErr, gbc);
        return panel;
    }
}
