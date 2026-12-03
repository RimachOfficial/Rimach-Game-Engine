package main;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextField;

/**
 * The editor's Preferences dialog: window size, game resolution, UI scale,
 * font size and frame pacing. The values are saved to settings.properties,
 * which export copies into the game.
 */
public final class PreferencesDialog {

    // ==========================================
    // 16:9 RESOLUTIONS
    // ==========================================

    /** Common 16:9 resolutions starting from 320×180. */
    private static final int[][] SIXTEEN_NINE_RES = {
        { 320,  180 },
        { 640,  360 },
        { 768,  432 },
        { 854,  480 },
        { 960,  540 },
        { 1024, 576 },
        { 1152, 648 },
        { 1280, 720 },
        { 1366, 768 },
        { 1536, 864 },
        { 1600, 900 },
        { 1920, 1080 },
        { 2560, 1440 },
    };

    private PreferencesDialog() {}

    /**
     * Shows the dialog over {@code window}. Apply saves to settings.properties.
     *
     * @param window the editor window
     */
    public static void open(JFrame window) {
        JDialog prefsDialog = new JDialog(window, "Preferences", true);
        prefsDialog.setLayout(new java.awt.GridLayout(8, 2, 10, 10));
        prefsDialog.setSize(420, 360);
        prefsDialog.setLocationRelativeTo(window);

        // --- Window base dimensions (editor window) ---
        prefsDialog.add(new JLabel(" Base Width:"));
        JTextField widthField = new JTextField(String.valueOf(SettingsManager.windowWidth));
        prefsDialog.add(widthField);

        prefsDialog.add(new JLabel(" Base Height:"));
        JTextField heightField = new JTextField(String.valueOf(SettingsManager.windowHeight));
        prefsDialog.add(heightField);

        // --- Game resolution ---
        prefsDialog.add(new JLabel(" Render Resolution (sharpness):"));
        JComboBox<String> resCombo = new JComboBox<>();
        int selectedIdx = 0;
        for (int i = 0; i < SIXTEEN_NINE_RES.length; i++) {
            String label = SIXTEEN_NINE_RES[i][0] + " × " + SIXTEEN_NINE_RES[i][1];
            resCombo.addItem(label);
            if (SIXTEEN_NINE_RES[i][0] == SettingsManager.gameResWidth
             && SIXTEEN_NINE_RES[i][1] == SettingsManager.gameResHeight) {
                selectedIdx = i;
            }
        }
        resCombo.setSelectedIndex(selectedIdx);
        prefsDialog.add(resCombo);

        // --- UI scale ---
        prefsDialog.add(new JLabel(" Custom UI Scale:"));
        JTextField scaleField = new JTextField(String.valueOf(SettingsManager.globalScale));
        prefsDialog.add(scaleField);

        // --- Font size ---
        prefsDialog.add(new JLabel(" Base Font Size:"));
        JTextField fontSizeField = new JTextField(String.valueOf(SettingsManager.baseFontSize));
        prefsDialog.add(fontSizeField);

        // --- Maximize ---
        prefsDialog.add(new JLabel(" Maximize & Auto-scale:"));
        JCheckBox maximizeCheckBox = new JCheckBox();
        maximizeCheckBox.setSelected(SettingsManager.isMaximized);
        prefsDialog.add(maximizeCheckBox);

        // --- Frame pacing (saved with the project and used by exported games) ---
        prefsDialog.add(new JLabel(" Frame Pacing:"));
        JComboBox<engine.timing.FramePacing> pacingCombo =
            new JComboBox<>(engine.timing.FramePacing.values());
        pacingCombo.setSelectedItem(engine.EngineSettings.framePacing);
        pacingCombo.setToolTipText("<html>parkNanos: waits for the next 60 Hz tick.<br>"
            + "VSync: draws at the display's refresh rate and syncs with the display.<br>"
            + "Saved in settings.properties and used by exported games.</html>");
        prefsDialog.add(pacingCombo);

        // --- Apply button (empty label for grid alignment) ---
        JButton applyButton = new JButton("Apply");
        applyButton.addActionListener(e -> {
            try {
                int newWidth = Integer.parseInt(widthField.getText());
                int newHeight = Integer.parseInt(heightField.getText());
                float newScale = Float.parseFloat(scaleField.getText());
                int newFontSize = Integer.parseInt(fontSizeField.getText());
                boolean maximize = maximizeCheckBox.isSelected();

                // Save game resolution from combo box
                int sel = resCombo.getSelectedIndex();
                if (sel >= 0 && sel < SIXTEEN_NINE_RES.length) {
                    SettingsManager.gameResWidth  = SIXTEEN_NINE_RES[sel][0];
                    SettingsManager.gameResHeight = SIXTEEN_NINE_RES[sel][1];
                }

                Object pacing = pacingCombo.getSelectedItem();
                if (pacing instanceof engine.timing.FramePacing) {
                    engine.EngineSettings.framePacing = (engine.timing.FramePacing) pacing;
                }

                SettingsManager.applySettings(newWidth, newHeight, newScale, newFontSize, maximize, window);

                // Sync the game panel's resolution constants
                GamePanel.refreshFromSettings();

                prefsDialog.dispose();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(prefsDialog, "Please enter valid numbers.", "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        prefsDialog.add(new JLabel());
        prefsDialog.add(applyButton);
        prefsDialog.setVisible(true);
    }
}
