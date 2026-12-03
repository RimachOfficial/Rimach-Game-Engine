package main;

import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;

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

        JMenuItem savePrefabItem = new JMenuItem("Save as Prefab...");
        savePrefabItem.addActionListener(e -> Main.savePrefabAction());

        editMenu.add(copyItem);
        editMenu.add(cutItem);
        editMenu.addSeparator();
        editMenu.add(pasteItem);
        editMenu.add(pasteSiblingItem);
        editMenu.addSeparator();
        editMenu.add(duplicateItem);
        editMenu.addSeparator();
        editMenu.add(savePrefabItem);
        return editMenu;
    }

    private void openPreferencesDialog() {
        PreferencesDialog.open(window);
    }
}