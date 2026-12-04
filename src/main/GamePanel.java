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

    /** True when stopGame() should reload the scene from prePlayScenePath (network sessions). */
    private boolean restoreSceneOnStop = false;

    /** The game camera for smooth follow, coordinate conversion, and view culling. */
    private final transient Camera camera =
        new Camera(engine.EngineSettings.designWidth, engine.EngineSettings.designHeight);

    /** The shared fixed-timestep game loop. */
    private transient GameLoop gameLoop;

    private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

    /** Tracks real FPS based on actual paintComponent completions. */
    private final transient FpsTracker fpsTracker = new FpsTracker();

    /** Processes launched via the Start Server / Open Client buttons. */
    private final List<Process> launchedProcesses = new ArrayList<>();

    /** In-editor networked client (non-null only while connected to a server). */
    private transient engine.net.ClientNetworkManager clientManager;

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

        // === Network Server / Client Launchers (left of Play/Stop) ===
        javax.swing.JButton startServerBtn = new javax.swing.JButton("\uD83D\uDDA5\uFE0F Start Server");
        startServerBtn.setToolTipText("Launch a headless dedicated server in a new terminal using the current scene");
        startServerBtn.addActionListener(e -> {
            String scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
            if (scenePath == null) {
                JOptionPane.showMessageDialog(this,
                    "Save the scene first before starting a server.",
                    "No Scene Path",
                    JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                // Resolve to absolute path
                java.io.File sceneFile = new java.io.File(scenePath);
                if (!sceneFile.isAbsolute()) {
                    sceneFile = new java.io.File(System.getProperty("user.dir"), scenePath);
                }
                String absScene = sceneFile.getCanonicalPath();
                String cp = "build/classes:lib/gson-2.14.0.jar";
                String cmd = "java -cp \"" + cp + "\" main.StandalonePlayer --server --scene \"" + absScene + "\"; echo; echo '=== Server stopped. Press Enter to close ==='; read";
                Process proc = launchTerminal("Rimach Server [" + sceneFile.getName() + "]", cmd);
                if (proc != null) {
                    launchedProcesses.add(proc);
                }
                System.out.println("[Launcher] Started server with scene: " + absScene);
            } catch (java.io.IOException ex) {
                System.err.println("[Launcher] Failed to launch server: " + ex.getMessage());
            }
        });

        javax.swing.JButton openClientBtn = new javax.swing.JButton("\uD83D\uDCBB Open Client");
        openClientBtn.setToolTipText("Launch a networked client in a new terminal connecting to 127.0.0.1:5455");
        openClientBtn.addActionListener(e -> {
            String scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
            if (scenePath == null) {
                JOptionPane.showMessageDialog(this,
                    "Save the scene first before opening a client.",
                    "No Scene Path",
                    JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                // Resolve to absolute path
                java.io.File sceneFile = new java.io.File(scenePath);
                if (!sceneFile.isAbsolute()) {
                    sceneFile = new java.io.File(System.getProperty("user.dir"), scenePath);
                }
                String absScene = sceneFile.getCanonicalPath();
                String cp = "build/classes:lib/gson-2.14.0.jar";
                String serverAddr = "127.0.0.1:5455";
                String cmd = "java -cp \"" + cp + "\" main.StandalonePlayer --debug --connect \"" + serverAddr + "\" --scene \"" + absScene + "\"; echo; echo '=== Client closed. Press Enter to exit ==='; read";
                Process proc = launchTerminal("Rimach Client [" + serverAddr + "]", cmd);
                if (proc != null) {
                    launchedProcesses.add(proc);
                }
                System.out.println("[Launcher] Started client with scene: " + absScene);
            } catch (java.io.IOException ex) {
                System.err.println("[Launcher] Failed to launch client: " + ex.getMessage());
            }
        });

        javax.swing.JButton terminateAllBtn = new javax.swing.JButton("\u2716 Terminate All");
        terminateAllBtn.setToolTipText("Close all server and client terminals launched from this editor");
        terminateAllBtn.addActionListener(e -> {
            int count = launchedProcesses.size();

            // 1. Kill the tracked Process objects (works for xterm/konsole/mate-terminal
            //    but NOT for gnome-terminal which daemonizes)
            for (Process p : launchedProcesses) {
                if (p.isAlive()) {
                    try {
                        p.destroyForcibly();
                        p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (Exception ignored) { }
                }
            }
            launchedProcesses.clear();

            // 2. Kill the bash shell running inside gnome-terminal windows.
            //    gnome-terminal daemonizes its windows under gnome-terminal-server, so
            //    the Process object we tracked is orphaned and destroy() does nothing.
            //    Killing the bash child causes gnome-terminal to close the window.
            //    This also works for any other terminal type.
            try {
                // Match bash processes whose -c argument contains "main.StandalonePlayer"
                // (both --server and --connect variants)
                Runtime.getRuntime().exec(new String[]{
                    "bash", "-c",
                    "pkill -f 'bash.*StandalonePlayer' 2>/dev/null; true"
                });
            } catch (java.io.IOException ignored) { }

            System.out.println("[Launcher] Terminated " + count + " process(es)");
        });

        javax.swing.JButton editorClientBtn = new javax.swing.JButton("\uD83C\uDF10 Net Client");
        editorClientBtn.setToolTipText("Connect the editor's game view to the running server (127.0.0.1:5455) as a live networked debug view");
        editorClientBtn.addActionListener(e -> {
            String scenePath = main.Main.activeScene != null ? main.Main.activeScene.getFilePath() : null;
            if (scenePath == null) {
                JOptionPane.showMessageDialog(this,
                    "Save the scene first before connecting as a networked client.",
                    "No Scene Path",
                    JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (gameLoop != null && gameLoop.isRunning()) {
                stopGame();
            }
            compileAllScripts();
            boolean ok = startNetworkClient("127.0.0.1", engine.GameConfig.DEFAULT_PORT);
            if (ok) {
                // Network session is now live — route Play/Pause/Stop through it.
                playBtn.setEnabled(false);
                pauseBtn.setEnabled(true);
                stopBtn.setEnabled(true);
                editorToolbar.setBackground(new Color(20, 70, 120));
                if (Main.getViewportTabs() != null) {
                    Main.getViewportTabs().setSelectedIndex(1);
                }
                this.requestFocusInWindow();
            } else {
                JOptionPane.showMessageDialog(this,
                    "Could not connect to the server at 127.0.0.1:" + engine.GameConfig.DEFAULT_PORT
                    + ".\nStart a server first using the 'Start Server' button.",
                    "Connection Failed",
                    JOptionPane.ERROR_MESSAGE);
            }
        });

        editorToolbar.add(editorClientBtn);
        editorToolbar.add(javax.swing.Box.createHorizontalStrut(10));
        editorToolbar.add(startServerBtn);
        editorToolbar.add(openClientBtn);
        editorToolbar.add(terminateAllBtn);
        editorToolbar.add(javax.swing.Box.createHorizontalStrut(20));
        editorToolbar.add(playBtn);
        editorToolbar.add(pauseBtn);
        editorToolbar.add(stopBtn);

        fpsLabel = new javax.swing.JLabel("FPS: 0");
        fpsLabel.setForeground(java.awt.Color.WHITE);
        editorToolbar.add(fpsLabel);

        this.addKeyListener(inputManager);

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

    /**
     * Launches a terminal emulator window running the given shell command.
     * Returns the Process directly (the terminal itself), so destroy() actually closes
     * the window — unlike going through a bash wrapper that daemonizes.
     */
    private static Process launchTerminal(String title, String cmd) throws java.io.IOException {
        String[] terminalCmd;
        // Prefer gnome-terminal; fallback to xterm, konsole, mate-terminal
        if (new java.io.File("/usr/bin/gnome-terminal").canExecute()
                || new java.io.File("/usr/local/bin/gnome-terminal").canExecute()) {
            // gnome-terminal -- bash -c '...' — the process IS the terminal
            terminalCmd = new String[] {
                "gnome-terminal", "--title", title, "--", "bash", "-c", cmd
            };
        } else if (new java.io.File("/usr/bin/xterm").canExecute()) {
            terminalCmd = new String[] {
                "xterm", "-T", title, "-e", "bash -c '" + cmd.replace("'", "'\\''") + "'"
            };
        } else if (new java.io.File("/usr/bin/konsole").canExecute()) {
            terminalCmd = new String[] {
                "konsole", "--new-tab", "-p", "tabtitle=" + title, "-e", "bash -c '" + cmd.replace("'", "'\\''") + "'"
            };
        } else if (new java.io.File("/usr/bin/mate-terminal").canExecute()) {
            terminalCmd = new String[] {
                "mate-terminal", "--title", title, "-e", "bash -c '" + cmd.replace("'", "'\\''") + "'"
            };
        } else {
            throw new java.io.IOException("No supported terminal found");
        }
        return Runtime.getRuntime().exec(terminalCmd, null, new java.io.File(System.getProperty("user.dir")));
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

    /**
     * Connects this editor's GamePanel to a running server and plays the scene
     * as a networked client — mirroring {@code StandalonePlayer.startWithClient()},
     * but keeping the editor panels (hierarchy, inspector, gizmos) live and driven
     * by the same {@code Main.activeScene}.
     *
     * @param host server hostname/IP
     * @param port server UDP port
     * @return true if connected and the networked game loop was started
     */
    public boolean startNetworkClient(String host, int port) {
        if (gameLoop != null && gameLoop.isRunning()) {
            System.out.println("[EditorNetwork] A game is already running. Stop it first.");
            return false;
        }
        if (clientManager != null && clientManager.isConnected()) {
            System.out.println("[EditorNetwork] Already connected.");
            return true;
        }
        engine.Scene scene = main.Main.activeScene;
        if (scene == null) {
            System.err.println("[EditorNetwork] No active scene.");
            return false;
        }

        clientManager = new engine.net.ClientNetworkManager();
        boolean connected = clientManager.connect(host, port);
        if (!connected) {
            clientManager = null;
            return false;
        }

        engine.EngineContext.setClientNetwork(clientManager);

        // Remember the on-disk scene so we can restore it after the session.
        prePlayScenePath = scene.getFilePath();
        restoreSceneOnStop = true;

        // 1. Strip remote PLAYER objects (mirrors StandalonePlayer.startWithClient)
        engine.net.ClientNetworkManager.stripRemotePlayerObjects(scene);

        // 2. Mark server-authoritative (synced) components as remote proxies on
        //    pre-assigned entities so server-driven AI does not run locally.
        engine.net.ClientNetworkManager.markPreAssignedSyncedComponents(scene);

        // 3. Place the local player (creating it from a spawner if the scene has
        //    none), move it to the server's spawn point and give it its netId.
        engine.GameObject local = clientManager.placeLocalPlayer(scene);
        if (local != null) {
            System.out.println("[EditorNetwork] Local player '" + local.Get_GameObjectName()
                + "' assigned netId " + clientManager.getAssignedNetId());
        }

        engine.EngineContext.initialize(main.Main.getCollisionSystem(), scene);

        fpsTracker.reset();
        engine.SceneLoader.setHost(new EditorPlayHost(null, main.Main::setActiveScene, this::showLoadedScene));
        gameLoop = startNetworkClientLoop(this::repaint);
        return true;
    }

    /** Starts the game loop as a networked client, draining snapshots + component states each tick. */
    private GameLoop startNetworkClientLoop(Runnable renderRequest) {
        engine.ParticleEmitter.startBackgroundThread();
        engine.ParallelRenderer.playStarted(camera, main.Main.activeScene);

        final long[] lastPingTimeMs = { 0L };
        final long PING_INTERVAL_MS = 500L;

        GameLoop loop = new GameLoop(dt -> {
            long nowMs = System.currentTimeMillis();
            engine.net.ClientNetworkManager cm = clientManager;
            if (cm != null && cm.isConnected() && nowMs - lastPingTimeMs[0] >= PING_INTERVAL_MS) {
                lastPingTimeMs[0] = nowMs;
                cm.sendPing();
            }

            // Standard tick
            GameLoopRunner.tick(dt, camera, main.Main.getCollisionSystem(), main.Main.activeScene, inputManager);

            // Auto-send local player input to the server
            if (cm != null && cm.isConnected() && inputManager != null) {
                for (engine.GameObject go : main.Main.activeScene.GetGameObjects()) {
                    engine.net.NetworkIdentity ni = go.GetComponent(engine.net.NetworkIdentity.class);
                    if (ni != null && ni.isLocalPlayer) {
                        cm.sendClientInput(
                            go.getGameObject_XPos(), go.getGameObject_YPos(),
                            inputManager.getKeyMask(), inputManager.getMouseMask(),
                            inputManager.getMouseX(), inputManager.getMouseY());
                        break;
                    }
                }
            }

            // Drain world snapshots and component-state packets
            if (cm != null && cm.isConnected()) {
                cm.applySnapshotsToScene(main.Main.activeScene);
                cm.applyComponentStatesToScene(main.Main.activeScene);
                cm.applyServerTimeToScene(main.Main.activeScene);
            }
        });

        loop.start(() -> {
            renderRequest.run();
            if (Main.editorPanel != null) {
                Main.editorPanel.markDirty();
            }
        });

        return loop;
    }

    public void stopGame() {
        fpsTracker.reset();
        if (pauseButton != null) {
            pauseButton.setText(PAUSE_LABEL);
        }
        GameLoopRunner.stop(gameLoop, () -> {
            gameLoop = null;
            // Disconnect any in-editor networked client
            if (clientManager != null) {
                clientManager.disconnect();
                clientManager = null;
            }
            engine.EngineContext.setClientNetwork(null);

            // Network sessions mutate the shared editor scene (strip remote players,
            // assign netIds, spawn RemotePlayer_X objects). Restore the on-disk scene
            // so the editor's working state is left exactly as it was.
            if (restoreSceneOnStop) {
                restoreSceneOnStop = false;
                String scenePath = prePlayScenePath;
                if (scenePath != null) {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        main.Main.loadSceneFromFile(scenePath);
                        if (Main.getViewportTabs() != null) {
                            Main.getViewportTabs().setSelectedIndex(0);
                        }
                    });
                }
            }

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

        // Networked sessions get the same debug HUD the standalone client shows
        // in --debug mode (FPS, frame time, tick profiling, ping RTT, packet counters).
        if (clientManager != null && clientManager.isConnected()) {
            engine.DebugOverlay.render(g2, fpsTracker, gameLoop);
        }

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
