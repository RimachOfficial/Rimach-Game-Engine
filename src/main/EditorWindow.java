package main;

import java.awt.BorderLayout;
import java.awt.event.KeyEvent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import engine.commands.CommandManager;

/**
 * Manages the editor's top-level JFrame and split pane layout.
 * <p>
 * Extracted from {@link Main} to separate window lifecycle and layout
 * management from the editor entry point.
 * </p>
 */
public final class EditorWindow {

    private final JFrame window;
    private final GamePanel gp;
    private final FileSystemPanel fspl;
    private final ObjectPanel objpl;
    private final PropertiesWindowPanel pwp;
    private final EditorPanel editorPanel;
    private final JPanel parentPanel;
    private final JTabbedPane viewportTabs;

    private JSplitPane verticalSplit;
    private JSplitPane leftSplit;
    private JSplitPane rightSplit;

    public EditorWindow() {
        this.window = new JFrame("Rimach Engine");
        this.gp = new GamePanel();
        this.fspl = new FileSystemPanel();
        this.objpl = Main.objpl;
        this.pwp = Main.pwp;
        this.editorPanel = new EditorPanel();
        this.viewportTabs = new JTabbedPane();
        this.parentPanel = new JPanel(new BorderLayout());
    }

    public JFrame getWindow() { return window; }
    public GamePanel getGamePanel() { return gp; }
    public EditorPanel getEditorPanel() { return editorPanel; }
    public JTabbedPane getViewportTabs() { return viewportTabs; }

    /**
     * Sets up the JFrame and all split panes.
     */
    public void initialize() {
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.setResizable(true);

        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent windowEvent) {
                if (Main.activeScene.isDirty() || Main.activeScene.getFilePath() == null) {
                    int choice = javax.swing.JOptionPane.showConfirmDialog(
                        window,
                        "Save current scene before exiting?",
                        "Save Scene",
                        javax.swing.JOptionPane.YES_NO_CANCEL_OPTION
                    );
                    if (choice == javax.swing.JOptionPane.CANCEL_OPTION) return;
                    if (choice == javax.swing.JOptionPane.YES_OPTION) {
                        Main.saveSceneAction();
                        if (Main.activeScene.getFilePath() == null) return;
                    }
                }
                SettingsManager.saveSettings();
                System.exit(0);
            }
        });

        // Wire editor refresh callback
        Main.activeScene.setEditorRefreshCallback(() -> editorPanel.markDirty());

        Main.activeScene.addListener(new engine.SceneListener() {
            @Override
            public void onHierarchyChanged() {
                objpl.RefreshList();
                editorPanel.markDirty();
                editorPanel.repaint();
            }
        });

        viewportTabs.addTab("🎨 Scene Editor", editorPanel);
        viewportTabs.addTab("🎮 Game Preview", gp);
        viewportTabs.addTab("📟 Console", ConsolePanel.getInstance());

        viewportTabs.addChangeListener(e -> {
            if (viewportTabs.getSelectedComponent() == editorPanel) {
                editorPanel.repaint();
            } else if (viewportTabs.getSelectedComponent() == gp) {
                gp.requestFocusInWindow();
            }
        });

        // Build split pane hierarchy
        rightSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, viewportTabs, pwp);
        rightSplit.setResizeWeight(1.0);
        rightSplit.setOneTouchExpandable(true);
        rightSplit.setBorder(null);
        rightSplit.setDividerSize(6);

        leftSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, objpl, rightSplit);
        leftSplit.setResizeWeight(0.0);
        leftSplit.setOneTouchExpandable(true);
        leftSplit.setBorder(null);
        leftSplit.setDividerSize(6);

        verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, leftSplit, fspl);
        verticalSplit.setResizeWeight(0.75);
        verticalSplit.setOneTouchExpandable(true);
        verticalSplit.setBorder(null);
        verticalSplit.setDividerSize(6);

        parentPanel.add(verticalSplit, BorderLayout.CENTER);
        parentPanel.add(gp.getEditorToolbar(), BorderLayout.NORTH);
    }

    /**
     * Finalizes the window: adds panels, wires shortcut manager, applies settings.
     */
    public void finalizeWindow() {
        window.add(parentPanel);
        gp.AddLabelToScreen("Welcome to Rimach Engine", BorderLayout.NORTH);

        // Wire command manager log
        CommandManager.getInstance().setLogCallback(message ->
            javax.swing.SwingUtilities.invokeLater(() -> ConsolePanel.writeLine(message)));

        SettingsManager.applySettings(
            SettingsManager.windowWidth,
            SettingsManager.windowHeight,
            SettingsManager.globalScale,
            SettingsManager.baseFontSize,
            SettingsManager.isMaximized,
            window
        );

        window.pack();

        SwingUtilities.invokeLater(() -> {
            leftSplit.setDividerLocation(0.16);
            rightSplit.setDividerLocation(0.84);
            verticalSplit.setDividerLocation(0.75);
        });

        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }
}