package main;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JCheckBox;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.GameLoop;
import engine.GameObject;
import engine.InputManager;
import engine.TimerManager;
import engine.ParticleEmitter;
import engine.ScreenShake;

public class GamePanel extends JPanel {

    final int originalTileSize = 16;
    final int scaling_of_tiles = 3;

    final int tileSize = originalTileSize * scaling_of_tiles;
    final int maxScreenCol = 16;
    final int maxScreenRow = 12;

    final int screenWidth = maxScreenCol * tileSize;
    final int screenHeight = maxScreenRow * tileSize;

    private JPanel editorToolbar;
    private javax.swing.JLabel fpsLabel;
    private final InputManager inputManager = new InputManager();

    private String prePlayScenePath = null;
    private final String BACKUP_FILE = "play_backup_scene.json";

    /** The game camera for smooth follow, coordinate conversion, and view culling. */
    private final Camera camera = new Camera(screenWidth, screenHeight);

    /** The shared fixed-timestep game loop. */
    private GameLoop gameLoop;

    private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

    /** Separate maximized game preview window (lazily created). */
    private GamePreviewWindow gamePreviewWindow;

    public GamePanel() {
        UI_Setup();

        // Register this panel's InputManager as the active one
        InputManager.setCurrent(inputManager);

        // Register this panel's Camera as the active one for component access
        Camera.setCurrent(camera);
    }

    /** Returns this panel's Camera (needed so GamePreviewWindow can restore it). */
    public Camera getCamera() {
        return camera;
    }

    /** Returns this panel's InputManager (needed so GamePreviewWindow can restore it). */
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

        JCheckBox maxWindowCheckBox = new JCheckBox("Maximized Window");
        maxWindowCheckBox.setBackground(Color.DARK_GRAY);
        maxWindowCheckBox.setForeground(Color.WHITE);
        maxWindowCheckBox.setFocusPainted(false);
        maxWindowCheckBox.setToolTipText("Auto-open a maximized game preview window when Play is pressed");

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
                    main.Main.activeScene = loaded;
                    attachSceneListener(main.Main.activeScene);
                    main.Main.objpl.RefreshList();
                    main.Main.pwp.showObject(null);
                }
            }

            // Open the maximized game preview window if the checkbox is checked
            if (maxWindowCheckBox.isSelected()) {
                // Use only the external maximized window — no in-tab game loop
                if (gamePreviewWindow == null) {
                    gamePreviewWindow = new GamePreviewWindow();
                }
            } else {
                // Use the in-tab game loop (original behaviour)
                startGame();
                if (Main.getViewportTabs() != null) {
                    Main.getViewportTabs().setSelectedIndex(1);
                }
            }

            playBtn.setEnabled(false);
            pauseBtn.setEnabled(true);
            stopBtn.setEnabled(true);
            editorToolbar.setBackground(new Color(100, 40, 40));

            // Request focus so keyboard input is captured immediately
            this.requestFocusInWindow();
        });

        pauseBtn.addActionListener(e -> {
            stopGame();
            playBtn.setEnabled(true);
            pauseBtn.setEnabled(false);
            editorToolbar.setBackground(new Color(100, 100, 40));

            // Close the game window if open
            closeGamePreviewWindow();
        });

        stopBtn.addActionListener(e -> {
            stopGame();
            playBtn.setEnabled(true);
            pauseBtn.setEnabled(false);
            stopBtn.setEnabled(false);
            editorToolbar.setBackground(Color.DARK_GRAY);

            // Close the game window if open
            closeGamePreviewWindow();

            // Full scene reload exactly like double-clicking a scene file.
            // Use the stored prePlayScenePath, but fall back to the current
            // active scene's file path if prePlayScenePath is stale (e.g. after
            // a Play-Pause-Play lifecycle that didn't re-enter the save block).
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
        editorToolbar.add(javax.swing.Box.createHorizontalStrut(10));
        editorToolbar.add(maxWindowCheckBox);
        editorToolbar.add(javax.swing.Box.createHorizontalStrut(20));

        fpsLabel = new javax.swing.JLabel("FPS: 0");
        fpsLabel.setForeground(java.awt.Color.WHITE); // Easy to read on Dark Gray
        editorToolbar.add(fpsLabel);

        // Attach listeners to the panel

        this.addKeyListener(inputManager);
        this.addMouseListener(inputManager);
        this.addMouseMotionListener(inputManager);

        // Request focus when the user clicks back into the game viewport
        this.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                requestFocusInWindow();
            }
        });

        // Vital: The panel must be focusable to receive KeyEvents!
        this.setFocusable(true);
        this.requestFocusInWindow();
    }

    /**
     * Called by GamePreviewWindow when the user manually closes the preview window
     * via the X button. Resets GamePanel's UI state to match the Stop button logic.
     */
    public void onGamePreviewWindowClosing() {
        // Clear any remaining particles from the stopped game loop
        engine.ParticleEmitter.clear();

        // Reset UI button state and toolbar color
        java.awt.Container parent = this.getParent();
        if (parent != null) {
            for (java.awt.Component comp : editorToolbar.getComponents()) {
                if (comp instanceof javax.swing.JButton) {
                    javax.swing.JButton btn = (javax.swing.JButton) comp;
                    String text = btn.getText();
                    if (text.contains("Play"))
                        btn.setEnabled(true);
                    else if (text.contains("Pause"))
                        btn.setEnabled(false);
                    else if (text.contains("Stop"))
                        btn.setEnabled(false);
                }
            }
        }
        editorToolbar.setBackground(Color.DARK_GRAY);

        // Null out the reference so a subsequent Play click re-creates the window
        gamePreviewWindow = null;

        // Restore active Camera and InputManager to this panel's instances
        Camera.setCurrent(camera);
        InputManager.setCurrent(inputManager);

        // Reload the original scene from disk to discard any runtime changes,
        // matching the Stop button behaviour.
        String scenePath = prePlayScenePath;
        if (scenePath == null || (main.Main.activeScene != null
                && !scenePath.equals(main.Main.activeScene.getFilePath()))) {
            scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
        }
        if (scenePath != null) {
            main.Main.loadSceneFromFile(scenePath);
        }

        // Switch back to the Scene Editor tab
        if (Main.getViewportTabs() != null) {
            Main.getViewportTabs().setSelectedIndex(0);
        }
    }

    /**
     * Helper method to reattach the hierarchy listener when the scene is hot-reloaded.
     * Clears any existing listeners first to prevent duplicate callbacks.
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

    /** Updates the FPS label text on the editor toolbar (polled from GameLoop). */
    public void updateFpsLabel(int fps) {
        if (fpsLabel != null) {
            fpsLabel.setText("FPS: " + fps);
        }
    }

    public void startGame() {
        if (gameLoop != null && gameLoop.isRunning())
            return;

        // Start the background particle simulation thread
        engine.ParticleEmitter.startBackgroundThread();

        gameLoop = new GameLoop(deltaSec -> {
            // Update camera first so rendering sees the latest position
            camera.update(deltaSec);
            updateEachObject();
            TimerManager.update(deltaSec);
            ScreenShake.update(deltaSec);
        });

        // Capture local copy so the lambda doesn't NPE if stopGame() nulls the field
        final GameLoop capturedLoop = gameLoop;
        capturedLoop.start(() -> {
            SwingUtilities.invokeLater(this::repaint);
            // Signal the editor's 2FPS idle timer that cached data is stale
            if (Main.editorPanel != null) {
                Main.editorPanel.markDirty();
            }
            // Push FPS to label (GameLoop tracks it internally)
            String fpsText = "FPS: " + capturedLoop.getFps();
            SwingUtilities.invokeLater(() -> {
                if (fpsLabel != null)
                    fpsLabel.setText(fpsText);
            });
        });
    }

    public void stopGame() {
        if (gameLoop != null) {
            gameLoop.stop();
            gameLoop = null;
        }
        engine.ParticleEmitter.clear();
        // Clear stale static state from runtime scripts
        userScripts.EnemyAI.clearAll();
        SwingUtilities.invokeLater(() -> {
            if (fpsLabel != null)
                fpsLabel.setText("FPS: 0");
        });
    }

    /** Closes the game preview window if it is open. */
    private void closeGamePreviewWindow() {
        if (gamePreviewWindow != null) {
            gamePreviewWindow.dispose();
            gamePreviewWindow = null;
        }
    }

    public void updateEachObject() {
        // Ensure this panel's InputManager is active during script updates
        InputManager.setCurrent(inputManager);

        if (main.Main.activeScene == null || main.Main.activeScene.GetGameObjects() == null) return;

        // 1. Ensure the tilemap is registered with the collision system.
        //    Re-register EVERY frame so that scene reloads or hot-swaps of the
        //    tilemap component are picked up immediately (the CollisionSystem is
        //    a static singleton that survives scene loads).
        engine.CollisionSystem cs = main.Main.getCollisionSystem();
        if (cs != null) {
            cs.clear();

            components.TilemapComponent found = null;
            for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
                components.TilemapComponent tm = obj.GetComponent(components.TilemapComponent.class);
                if (tm != null) {
                    found = tm;
                    break;
                }
            }
            cs.setTilemap(found);
        }

        // 2. Per-phase sweeps across ALL objects (global phase ordering)
        //    Phase order: EarlyUpdate → Update → FixedUpdate → LateUpdate
        //    This guarantees colliders are registered (EarlyUpdate) BEFORE
        //    any overlap queries run (Update/FixedUpdate).

        // Phase 1: EarlyUpdate — register colliders, input polling
        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
            obj.runPhaseEarlyUpdate();
        }

        // Phase 2: Update — gameplay logic, overlap detection
        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
            obj.runPhaseUpdate();
        }

        // Phase 3: FixedUpdate — physics, moveAndCollide
        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
            obj.runPhaseFixedUpdate();
        }

        // Phase 4: LateUpdate — camera follow, UI positioning
        for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
            obj.runPhaseLateUpdate();
        }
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
        ConsolePanel.writeLine("Compiling all scripts...");
        File scriptDir = new File("src/userScripts");
        File[] files = scriptDir.listFiles((dir, name) -> name.endsWith(".java"));

        if (files == null || files.length == 0) {
            ConsolePanel.writeLine("No scripts found to compile.");
            return;
        }

        javax.tools.JavaCompiler compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        String classPath = "lib/gson-2.14.0.jar" + File.pathSeparator + "bin";

        boolean anyFailed = false;
        for (File sourceFile : files) {
            ByteArrayOutputStream errStream = new ByteArrayOutputStream();
            PrintStream errPrintStream = new PrintStream(errStream);

            int result = compiler.run(null, null, errPrintStream,
                    "-d", "bin",
                    "-cp", classPath,
                    sourceFile.getPath());

            errPrintStream.close();

            String errorOutput = errStream.toString();
            if (result != 0) {
                ConsolePanel.writeLine("FAILED: " + sourceFile.getName());
                ConsolePanel.writeLine(errorOutput);
                anyFailed = true;
            } else {
                ConsolePanel.writeLine("OK: " + sourceFile.getName());
            }
        }

        // Discard old class loaders so the next script load or scene deserialization
        // picks up the freshly compiled bytecode instead of stale cached classes.
        if (!anyFailed) {
            PropertiesWindowPanel.reloadScriptClassLoader();
        }
        ConsolePanel.writeLine("Compilation finished.");
    }

    @Override
    protected void paintComponent(java.awt.Graphics g) {
        super.paintComponent(g);
        if (main.Main.activeScene == null || main.Main.activeScene.GetGameObjects() == null)
            return;

        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;

        // Only apply camera transform during gameplay, not in the editor view
        boolean inGameplay = gameLoop != null && gameLoop.isRunning();

        if (inGameplay) {
            // Update viewport size to match actual panel dimensions (handles resize)
            camera.setViewportSize(getWidth(), getHeight());
            
            // Apply camera transform FIRST, then screen shake in camera space
            camera.applyTransform(g2);
            g2.translate(ScreenShake.getOffsetX(), ScreenShake.getOffsetY());
        }

        flatList.clear();
        flattenHierarchy(main.Main.activeScene.GetGameObjects(), flatList);
        flatList.sort(java.util.Comparator.comparingInt(GameObject::getRenderLayer));

        for (GameObject obj : flatList) {
            if (obj.getGameObjectScripts() != null) {
                for (engine.ScriptObject script : obj.getGameObjectScripts()) {
                    script.Render(g2, obj);
                }
            }
        }

        // Render particles in world space (camera transform still active)
        if (inGameplay) {
            ParticleEmitter.render(g2);
        }

        if (inGameplay) {
            // Undo screen shake first, then restore camera transform
            g2.translate(-ScreenShake.getOffsetX(), -ScreenShake.getOffsetY());
            camera.restoreTransform(g2);
        }

        java.awt.Toolkit.getDefaultToolkit().sync();
    }

    private void flattenHierarchy(java.util.List<GameObject> sourceList, java.util.List<GameObject> flatList) {
        if (sourceList == null)
            return;
        for (GameObject obj : sourceList) {
            flatList.add(obj);
            flattenHierarchy(obj.getChildren(), flatList);
        }
    }

}