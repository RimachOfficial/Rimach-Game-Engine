package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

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

@SuppressWarnings("this-escape")
public class GamePanel extends JPanel {
    private static final long serialVersionUID = 1L;

    /**
     * Render resolution (set via Preferences): how many pixels a frame is drawn
     * with. It only changes sharpness; what the game shows is set by the design
     * resolution ({@link engine.EngineSettings#designWidth}).
     */
    public static int GAME_WIDTH  = SettingsManager.gameResWidth;
    public static int GAME_HEIGHT = SettingsManager.gameResHeight;

    /** Grid dimensions in tiles. */
    public static final int MAX_SCREEN_COL = 16;
    public static final int MAX_SCREEN_ROW = 9;

    /** Tile size in pixels — derived from current resolution so the grid stays 16×9. */
    public static int tileSize = 48;

    /** Current game buffer dimensions (from SettingsManager). */
    public static int screenWidth  = SettingsManager.gameResWidth;
    public static int screenHeight = SettingsManager.gameResHeight;

    /**
     * Re-syncs resolution and tile size from SettingsManager.
     * Call after the user changes the game resolution in Preferences.
     */
    public static void refreshFromSettings() {
        screenWidth  = SettingsManager.gameResWidth;
        screenHeight = SettingsManager.gameResHeight;
        GAME_WIDTH  = screenWidth;
        GAME_HEIGHT = screenHeight;
        tileSize = screenWidth / MAX_SCREEN_COL; // derived dynamically
    }

    private JPanel editorToolbar;
    private javax.swing.JLabel fpsLabel;
    private final transient InputManager inputManager = new InputManager();

    private String prePlayScenePath = null;
    private final String BACKUP_FILE = "play_backup_scene.json";
    /** The editor's scene as it was when Play was pressed; Stop gives it back. */
    private final PlaySnapshot playSnapshot = new PlaySnapshot(BACKUP_FILE);

    /** The game camera for smooth follow, coordinate conversion, and view culling. */
    private final transient Camera camera =
        new Camera(engine.EngineSettings.designWidth, engine.EngineSettings.designHeight);

    /** The shared fixed-timestep game loop. */
    private transient GameLoop gameLoop;

    private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

    /** Tracks real FPS based on actual paintComponent completions. */
    private final transient FpsTracker fpsTracker = new FpsTracker();

    // ==========================================
    // GAME VIEW (design resolution, fitted to the panel)
    // ==========================================
    /** Draws the game at the render resolution and fits it into this panel. */
    private final transient engine.GameView gameView =
        new engine.GameView(engine.EngineSettings.designWidth, engine.EngineSettings.designHeight);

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

        // Fit the game view to the panel when it is resized (not every frame)
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                gameView.setPanelSize(getWidth(), getHeight());
                repaint();
            }
        });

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
        javax.swing.JButton pauseBtn = new javax.swing.JButton(PAUSE_LABEL);
        pauseButton = pauseBtn;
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

                // 1. Remember the editor's scene (unsaved edits included) so Stop can give it back
                prePlayScenePath = main.Main.activeScene.getFilePath();
                playSnapshot.take(main.Main.activeScene);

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
            if (gameLoop == null || !gameLoop.isRunning()) return;
            // Freeze or continue the running game in place: scripts, timers,
            // physics and particles keep their state; the last frame stays drawn.
            boolean pause = !gameLoop.isPaused();
            GameLoopRunner.setPaused(gameLoop, pause);
            pauseBtn.setText(pause ? RESUME_LABEL : PAUSE_LABEL);
            editorToolbar.setBackground(pause ? new Color(100, 100, 40) : new Color(100, 40, 40));
            this.requestFocusInWindow();
        });

        stopBtn.addActionListener(e -> {
            stopGame();
            playBtn.setEnabled(true);
            pauseBtn.setEnabled(false);
            stopBtn.setEnabled(false);
            editorToolbar.setBackground(Color.DARK_GRAY);

            if (playSnapshot.isPlaying()) {
                // Back to the scene being edited when Play was pressed, unsaved edits included,
                // even if the game switched to other scenes meanwhile
                engine.Scene edited = playSnapshot.restore();
                if (edited != null) {
                    main.Main.showSceneInEditor(edited);
                } else if (prePlayScenePath != null) {
                    main.Main.loadSceneFromFile(prePlayScenePath);
                }
            } else {
                // Full scene reload exactly like double-clicking a scene file.
                String scenePath = prePlayScenePath;
                if (scenePath == null || (main.Main.activeScene != null
                        && !scenePath.equals(main.Main.activeScene.getFilePath()))) {
                    scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
                }
                if (scenePath != null) {
                    main.Main.loadSceneFromFile(scenePath);
                }
            }

            if (Main.getViewportTabs() != null) {
                Main.getViewportTabs().setSelectedIndex(0);
            }
        });

        editorToolbar.add(playBtn);
        editorToolbar.add(pauseBtn);
        editorToolbar.add(stopBtn);

        fpsLabel = new javax.swing.JLabel("FPS: 0");
        fpsLabel.setForeground(java.awt.Color.WHITE);
        editorToolbar.add(fpsLabel);

        this.addKeyListener(inputManager);
        this.addMouseWheelListener(inputManager);
        this.setFocusTraversalKeysEnabled(false);   // Tab reaches the game (text input completion)

        // Wrap mouse listeners to convert screen coords → game coords before forwarding
        this.addMouseListener(wrapMouseListener(inputManager));
        this.addMouseMotionListener(wrapMouseMotionListener(inputManager));

        this.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                requestFocusInWindow();
            }
        });

        this.setFocusable(true);
        this.requestFocusInWindow();
    }

    /** Shows a scene loaded during play in the hierarchy and inspector. */
    private void showLoadedScene(engine.Scene scene) {
        if (main.Main.objpl == null || main.Main.editorPanel == null) return;
        attachSceneListener(scene);
        scene.setEditorRefreshCallback(() -> main.Main.editorPanel.markDirty());
        main.Main.objpl.RefreshList();
        if (main.Main.pwp != null) main.Main.pwp.showObject(null);
        main.Main.editorPanel.markDirty();
    }

    /**
     * Helper method to reattach the hierarchy listener when the scene is hot-reloaded.
     */
    private void attachSceneListener(engine.Scene scene) {
        scene.clearListeners();
        scene.addListener(new EditorSceneListener(main.Main.objpl, main.Main.editorPanel));
    }

    /** @return the editor's scene as it was when Play was pressed (playing until Stop) */
    public PlaySnapshot getPlaySnapshot() {
        return playSnapshot;
    }

    public JPanel getEditorToolbar() {
        return this.editorToolbar;
    }

    public void updateFpsLabel(int fps) {
        if (fpsLabel != null) {
            fpsLabel.setText("FPS: " + fps);
        }
    }

    private static final String PAUSE_LABEL = "\u23F8 Pause";
    private static final String RESUME_LABEL = "\u25B6 Resume";

    /** The toolbar's Pause/Resume button (its label is reset when play stops). */
    private javax.swing.JButton pauseButton;

    public void startGame() {
        if (gameLoop != null && gameLoop.isRunning())
            return;

        fpsTracker.reset();
        // A scene loaded during play (say, R restarting a level) becomes the one shown here
        engine.SceneLoader.setHost(new EditorPlayHost(BACKUP_FILE, main.Main::setActiveScene, this::showLoadedScene));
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
        if (pauseButton != null) {
            pauseButton.setText(PAUSE_LABEL);
        }
        GameLoopRunner.stop(gameLoop, () -> {
            gameLoop = null;
            // Let scripts clean up shared state (e.g. static lists) before the next run
            engine.ScriptHooks.notifyPlayStopped(main.Main.activeScene);
        });
    }

    public void AddLabelToScreen(String t, Object Anchor) {
        JLabel label = new JLabel("", SwingConstants.CENTER);
        label.setForeground(Color.YELLOW);
        this.add(label, Anchor);
        new TextDisplay(t, label);
    }

    public void AddLabelToScreen(String t, components.UILabelComponent targetScript) {
        engine.TypewriterEffect.start(t, shown -> targetScript.text = shown);
    }

    private void compileAllScripts() {
        main.inspector.ScriptCompiler.compileAll();
    }

    // ==========================================
    // MOUSE INPUT — Screen → Game coordinate conversion
    // ==========================================

    /**
     * Wraps a MouseListener so that mouse coordinates are converted from
     * panel-pixel space to game-buffer space (accounting for letterbox).
     */
    private java.awt.event.MouseListener wrapMouseListener(
            final java.awt.event.MouseListener target) {
        return new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                target.mousePressed(convertMouseEvent(e));
            }
            @Override public void mouseReleased(MouseEvent e) {
                target.mouseReleased(convertMouseEvent(e));
            }
            @Override public void mouseClicked(MouseEvent e) {
                target.mouseClicked(convertMouseEvent(e));
            }
            @Override public void mouseEntered(MouseEvent e) {
                target.mouseEntered(convertMouseEvent(e));
            }
            @Override public void mouseExited(MouseEvent e) {
                target.mouseExited(convertMouseEvent(e));
            }
            private MouseEvent convertMouseEvent(MouseEvent e) {
                int gx = screenToGameX(e.getX());
                int gy = screenToGameY(e.getY());
                return new MouseEvent(
                    (java.awt.Component) e.getSource(), e.getID(), e.getWhen(),
                    e.getModifiersEx(), gx, gy, e.getClickCount(),
                    e.isPopupTrigger(), e.getButton());
            }
        };
    }

    /**
     * Wraps a MouseMotionListener so that mouse coordinates are converted from
     * panel-pixel space to game-buffer space (accounting for letterbox).
     */
    private java.awt.event.MouseMotionListener wrapMouseMotionListener(
            final java.awt.event.MouseMotionListener target) {
        return new java.awt.event.MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                target.mouseMoved(convertMouseEvent(e));
            }
            @Override public void mouseDragged(MouseEvent e) {
                target.mouseDragged(convertMouseEvent(e));
            }
            private MouseEvent convertMouseEvent(MouseEvent e) {
                int gx = screenToGameX(e.getX());
                int gy = screenToGameY(e.getY());
                return new MouseEvent(
                    (java.awt.Component) e.getSource(), e.getID(), e.getWhen(),
                    e.getModifiersEx(), gx, gy, e.getClickCount(),
                    e.isPopupTrigger(), e.getButton());
            }
        };
    }

    /** A panel x as a design x (the game pixels the mouse reports). */
    private int screenToGameX(int screenX) {
        return gameView.toDesignX(screenX);
    }

    /** A panel y as a design y (the game pixels the mouse reports). */
    private int screenToGameY(int screenY) {
        return gameView.toDesignY(screenY);
    }

    // ==========================================
    // RENDERING — Fixed-resolution + letterbox
    // ==========================================

    @Override
    protected void paintComponent(java.awt.Graphics g) {
        super.paintComponent(g);
        if (main.Main.activeScene == null || main.Main.activeScene.GetGameObjects() == null)
            return;

        // The fit is normally worked out on resize; this only catches the first
        // paint and a changed render resolution (both no-ops when unchanged).
        gameView.setPanelSize(getWidth(), getHeight());
        gameView.setRenderSize(screenWidth, screenHeight);
        if (gameView.getViewWidth() <= 0 || gameView.getViewHeight() <= 0) return;

        boolean isGameplay = gameLoop != null && gameLoop.isRunning();
        gameView.renderFrame(main.Main.activeScene, camera, flatList, isGameplay);
        Graphics2D g2 = (Graphics2D) g;
        gameView.present(g2);
        int drawX = gameView.getViewX(), drawY = gameView.getViewY();
        int drawW = gameView.getViewWidth(), drawH = gameView.getViewHeight();

        fpsTracker.recordFrame();

        // Screen-space HUDs (ScreenSpaceRenderer scripts) — same post-blit system as DebugOverlay:
        // crisp at every window resolution, anchored/clamped inside the
        // letterboxed camera-view rect. The scene is passed explicitly (the
        // same one being drawn) so the HUD instance the inspector edits is
        // exactly the one rendered — a hidden EngineContext lookup can point
        // at a stale scene instance.
        engine.ScriptHooks.renderScreenSpace(
                main.Main.activeScene, g2, drawX, drawY, drawW, drawH);
    }
}
