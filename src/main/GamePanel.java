package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.FpsTracker;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.SceneRenderer;

@SuppressWarnings("this-escape")
public class GamePanel extends JPanel {
    private static final long serialVersionUID = 1L;

    final int originalTileSize = 16;
    final int scaling_of_tiles = 3;

    final int tileSize = originalTileSize * scaling_of_tiles;
    final int maxScreenCol = 16;
    final int maxScreenRow = 12;

    final int screenWidth = maxScreenCol * tileSize;
    final int screenHeight = maxScreenRow * tileSize;

    private JPanel editorToolbar;
    private javax.swing.JLabel fpsLabel;
    private final transient InputManager inputManager = new InputManager();

    private String prePlayScenePath = null;
    private final String BACKUP_FILE = "play_backup_scene.json";

    /** The game camera for smooth follow, coordinate conversion, and view culling. */
    private final transient Camera camera = new Camera(screenWidth, screenHeight);

    /** The shared fixed-timestep game loop. */
    private transient GameLoop gameLoop;

    private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

    /** Tracks real FPS based on actual paintComponent completions. */
    private final transient FpsTracker fpsTracker = new FpsTracker();

    /** Returns the FPS tracker so external canvases can record frames too. */
    public FpsTracker getFpsTracker() {
        return fpsTracker;
    }

    public GamePanel() {
        UI_Setup();

        // Register this panel's InputManager as the active one
        InputManager.setCurrent(inputManager);

        // Register this panel's Camera as the active one for component access
        Camera.setCurrent(camera);

        // Wire collision system for light shadow extrusion
        LightSystem.setCollisionSystem(main.Main.getCollisionSystem());

        // Wire FPS tracker to update the label when paintComponent completes
        fpsTracker.setListener(fps -> {
            SwingUtilities.invokeLater(() -> updateFpsLabel(fps));
        });
    }

    /** Returns this panel's Camera (needed for external access). */
    public Camera getCamera() {
        return camera;
    }

    /** Returns this panel's InputManager (needed for external access). */
    public InputManager getInputManager() {
        return inputManager;
    }

    private void UI_Setup() {
        this.setPreferredSize(new Dimension(screenWidth, screenHeight));
        this.setBackground(Color.BLACK);
        this.setDoubleBuffered(true);
        this.setLayout(new BorderLayout());

        editorToolbar = new JPanel();
        editorToolbar.setBackground(Color.DARK_GRAY);

        javax.swing.JButton playBtn = new javax.swing.JButton("\u25B6 Play");
        javax.swing.JButton pauseBtn = new javax.swing.JButton("\u23F8 Pause");
        javax.swing.JButton stopBtn = new javax.swing.JButton("\u23F9 Stop");

        pauseBtn.setEnabled(false);
        stopBtn.setEnabled(false);

        playBtn.addActionListener(e -> {
            ConsolePanel.clear();
            if (!stopBtn.isEnabled()) {
                // Check if scene has unsaved changes before playing
                if (main.Main.activeScene.isDirty() || main.Main.activeScene.getFilePath() == null) {
                    int choice = JOptionPane.showConfirmDialog(
                            SwingUtilities.getWindowAncestor(this),
                            "Scene has unsaved changes. Save before playing?",
                            "Save Scene",
                            JOptionPane.YES_NO_CANCEL_OPTION);
                    if (choice == JOptionPane.CANCEL_OPTION)
                        return;
                    if (choice == JOptionPane.YES_OPTION) {
                        main.Main.saveSceneAction();
                        // If user cancelled the save dialog, filePath will still be null
                        if (main.Main.activeScene.getFilePath() == null)
                            return;
                    }
                }

                // 1. Store original file path and auto-save the backup
                prePlayScenePath = main.Main.activeScene.getFilePath();
                main.Main.activeScene.saveScene(BACKUP_FILE);
                main.Main.activeScene.setFilePath(prePlayScenePath); // Revert internal path immediately

                // 2. Compile any IDE changes
                compileAllScripts();

                // 3. Reload the backup immediately to inject the freshly compiled classes
                engine.Scene loaded = engine.Scene.loadScene(BACKUP_FILE);
                if (loaded != null) {
                    loaded.setFilePath(prePlayScenePath);
                    main.Main.setActiveScene(loaded);
                    attachSceneListener(main.Main.activeScene);
                    main.Main.objpl.RefreshList();
                    main.Main.pwp.showObject(null);
                }
            }

            // Start in-tab gameplay
            startGame();
            if (Main.getViewportTabs() != null) {
                Main.getViewportTabs().setSelectedIndex(1);
            }

            playBtn.setEnabled(false);
            pauseBtn.setEnabled(true);
            stopBtn.setEnabled(true);
            editorToolbar.setBackground(new Color(100, 40, 40));

            this.requestFocusInWindow();
        });

        pauseBtn.addActionListener(e -> {
            stopGame();
            playBtn.setEnabled(true);
            pauseBtn.setEnabled(false);
            editorToolbar.setBackground(new Color(100, 100, 40));
        });

        stopBtn.addActionListener(e -> {
            stopGame();
            playBtn.setEnabled(true);
            pauseBtn.setEnabled(false);
            stopBtn.setEnabled(false);
            editorToolbar.setBackground(Color.DARK_GRAY);

            // Full scene reload exactly like double-clicking a scene file.
            String scenePath = prePlayScenePath;
            if (scenePath == null || (main.Main.activeScene != null
                    && !scenePath.equals(main.Main.activeScene.getFilePath()))) {
                scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
            }
            if (scenePath != null) {
                main.Main.loadSceneFromFile(scenePath);
            }

            if (Main.getViewportTabs() != null) {
                Main.getViewportTabs().setSelectedIndex(0);
            }
        });

        editorToolbar.add(playBtn);
        editorToolbar.add(pauseBtn);
        editorToolbar.add(stopBtn);
        editorToolbar.add(javax.swing.Box.createHorizontalStrut(20));

        fpsLabel = new javax.swing.JLabel("FPS: 0");
        fpsLabel.setForeground(java.awt.Color.WHITE);
        editorToolbar.add(fpsLabel);

        this.addKeyListener(inputManager);
        this.addMouseListener(inputManager);
        this.addMouseMotionListener(inputManager);

        this.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                requestFocusInWindow();
            }
        });

        this.setFocusable(true);
        this.requestFocusInWindow();
    }

    /**
     * Helper method to reattach the hierarchy listener when the scene is hot-reloaded.
     */
    private void attachSceneListener(engine.Scene scene) {
        scene.clearListeners();
        scene.addListener(new engine.SceneListener() {
            @Override
            public void onHierarchyChanged() {
                main.Main.objpl.RefreshList();
                main.Main.editorPanel.repaint();
            }
        });
    }

    public JPanel getEditorToolbar() {
        return this.editorToolbar;
    }

    public void updateFpsLabel(int fps) {
        if (fpsLabel != null) {
            fpsLabel.setText("FPS: " + fps);
        }
    }

    public void startGame() {
        if (gameLoop != null && gameLoop.isRunning())
            return;

        fpsTracker.reset();
        gameLoop = GameLoopRunner.start(
            camera,
            main.Main.getCollisionSystem(),
            main.Main.activeScene,
            inputManager,
            this::repaint,
            null,
            () -> {
                if (Main.editorPanel != null) {
                    Main.editorPanel.markDirty();
                }
            }
        );
    }

    public void stopGame() {
        fpsTracker.reset();
        GameLoopRunner.stop(gameLoop, () -> {
            gameLoop = null;
            userScripts.EnemyAI.clearAll();
        });
    }

    public void AddLabelToScreen(String t, Object Anchor) {
        JLabel label = new JLabel("", SwingConstants.CENTER);
        label.setForeground(Color.YELLOW);
        this.add(label, Anchor);
        new TextDisplay(t, label);
    }

    public void AddLabelToScreen(String t, components.UILabelComponent targetScript) {
        new TextDisplay(t, targetScript);
    }

    private void compileAllScripts() {
        main.inspector.ScriptCompiler.compileAll();
    }

    @Override
    protected void paintComponent(java.awt.Graphics g) {
        super.paintComponent(g);
        if (main.Main.activeScene == null || main.Main.activeScene.GetGameObjects() == null)
            return;

        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;

        // Update viewport size to match actual panel dimensions (handles resize)
        camera.setViewportSize(getWidth(), getHeight());

        // When game loop is running: gameplay mode (camera + shake + particles + lights).
        // Otherwise: editor mode (static scene, no lights).
        boolean isGameplay = gameLoop != null && gameLoop.isRunning();
        SceneRenderer.renderScene(g2, camera, main.Main.activeScene, flatList, isGameplay);

        if (isGameplay) {
            LightSystem.render(g2, getWidth(), getHeight(), camera);
        }

        fpsTracker.recordFrame();
    }
}