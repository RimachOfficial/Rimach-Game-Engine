package main;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JTextField;

/**
 * Creates and manages the editor's menu bar (File, Edit, Tools, Help).
 * <p>
 * Extracted from {@link Main} to separate menu construction from the entry point.
 * </p>
 */
public final class MenuBarManager {

    private final JFrame window;

    public MenuBarManager(JFrame window) {
        this.window = window;
    }

    /**
     * Builds the full menu bar and attaches it to the window.
     */
    public JMenuBar createMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        menuBar.add(createFileMenu());
        menuBar.add(createToolsMenu());
        menuBar.add(createEditMenu());
        return menuBar;
    }

    private JMenu createFileMenu() {
        JMenu fileMenu = new JMenu("File");

        JMenuItem saveItem = new JMenuItem("Save Scene");
        saveItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_S, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        saveItem.addActionListener(e -> Main.saveSceneAction());

        JMenuItem saveAsItem = new JMenuItem("Save Scene As...");
        saveAsItem.addActionListener(e -> Main.saveSceneAsAction());

        JMenuItem openItem = new JMenuItem("Open Scene");
        openItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_O, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        openItem.addActionListener(e -> Main.openSceneAction());

        JMenuItem closeItem = new JMenuItem("Close");
        closeItem.addActionListener(e -> System.exit(0));

        JMenuItem preferencesItem = new JMenuItem("Preferences...");
        preferencesItem.addActionListener(e -> openPreferencesDialog());

        JMenuItem exportItem = new JMenuItem("Export Project...");
        exportItem.addActionListener(e ->
            JOptionPane.showMessageDialog(window,
                "Export functionality is currently in development.",
                "Export Project",
                JOptionPane.INFORMATION_MESSAGE));

        fileMenu.add(openItem);
        fileMenu.addSeparator();
        fileMenu.add(saveItem);
        fileMenu.add(saveAsItem);
        fileMenu.addSeparator();
        fileMenu.add(closeItem);
        fileMenu.addSeparator();
        fileMenu.add(preferencesItem);
        fileMenu.add(exportItem);
        return fileMenu;
    }

    private JMenu createToolsMenu() {
        JMenu toolsMenu = new JMenu("Tools");

        JMenuItem spriteSheetEditorItem = new JMenuItem("Sprite Sheet Editor...");
        spriteSheetEditorItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_T,
            java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        spriteSheetEditorItem.addActionListener(e -> SpriteSheetEditorDialog.open(window));

        JMenuItem tilemapEditorItem = new JMenuItem("Tilemap Editor...");
        tilemapEditorItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_T,
            java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK | java.awt.event.InputEvent.ALT_DOWN_MASK));
        tilemapEditorItem.addActionListener(e -> TilemapEditorDialog.open(window));

        toolsMenu.add(spriteSheetEditorItem);
        toolsMenu.add(tilemapEditorItem);
        return toolsMenu;
    }

    private JMenu createEditMenu() {
        JMenu editMenu = new JMenu("Edit");

        JMenuItem copyItem = new JMenuItem("Copy");
        copyItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_C, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        copyItem.addActionListener(e -> Main.copySelectedObject());

        JMenuItem cutItem = new JMenuItem("Cut");
        cutItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_X, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        cutItem.addActionListener(e -> Main.cutSelectedObject());

        JMenuItem pasteItem = new JMenuItem("Paste as Child");
        pasteItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_V, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        pasteItem.addActionListener(e -> Main.pasteAsChild());

        JMenuItem pasteSiblingItem = new JMenuItem("Paste as Sibling");
        pasteSiblingItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_V, java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
        pasteSiblingItem.addActionListener(e -> Main.pasteAsSibling());

        JMenuItem duplicateItem = new JMenuItem("Duplicate");
        duplicateItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
            java.awt.event.KeyEvent.VK_D, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        duplicateItem.addActionListener(e -> Main.duplicateSelectedObject());

        editMenu.add(copyItem);
        editMenu.add(cutItem);
        editMenu.addSeparator();
        editMenu.add(pasteItem);
        editMenu.add(pasteSiblingItem);
        editMenu.addSeparator();
        editMenu.add(duplicateItem);
        return editMenu;
    }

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

    private void openPreferencesDialog() {
        JDialog prefsDialog = new JDialog(window, "Preferences", true);
        prefsDialog.setLayout(new java.awt.GridLayout(7, 2, 10, 10));
        prefsDialog.setSize(380, 320);
        prefsDialog.setLocationRelativeTo(window);

        // --- Window base dimensions (editor window) ---
        prefsDialog.add(new JLabel(" Base Width:"));
        JTextField widthField = new JTextField(String.valueOf(SettingsManager.windowWidth));
        prefsDialog.add(widthField);

        prefsDialog.add(new JLabel(" Base Height:"));
        JTextField heightField = new JTextField(String.valueOf(SettingsManager.windowHeight));
        prefsDialog.add(heightField);

        // --- Game resolution ---
        prefsDialog.add(new JLabel(" Game Resolution (16:9):"));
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