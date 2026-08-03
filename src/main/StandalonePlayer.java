package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.CollisionSystem;
import engine.DebugOverlay;
import engine.EngineContext;
import engine.FpsTracker;
import engine.GameConfig;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.Scene;
import engine.SceneRenderer;
import engine.SceneUpdater;
import engine.net.ClientNetworkManager;
import engine.net.ServerNetworkManager;

/**
 * Standalone entry point for the Rimach Game Engine export pipeline.
 * <p>
 * Runs a game scene in a native window with no editor UI whatsoever.
 * Designed to be packaged via {@code jpackage} into a native executable
 * that bundles the JRE and sits next to a local {@code ./assets/} folder.
 * </p>
 *
 * <h3>CLI Usage</h3>
 * <pre>{@code
 *   java -cp ... main.StandalonePlayer \
 *       --scene scenes/DEMO_scene.json \
 *       --assets ./assets
 *       [--debug]
 * }</pre>
 *
 * <h3>Network Modes</h3>
 * <pre>{@code
 *   # Dedicated server (no window, 20 Hz snapshot broadcast)
 *   java -cp ... main.StandalonePlayer --server --scene scenes/DEMO_scene.json
 *
 *   # Networked client (connects to server)
 *   java -cp ... main.StandalonePlayer --connect 127.0.0.1:5455 --scene scenes/DEMO_scene.json
 * }</pre>
 *
 * <h3>Defaults</h3>
 * <ul>
 *   <li>{@code --scene} → {@code scene.json} (in CWD)</li>
 *   <li>{@code --assets} → {@code ./assets} (relative to CWD)</li>
 *   <li>{@code --debug} → debug mode disabled by default</li>
 * </ul>
 */
public class StandalonePlayer {

    // ==========================================
    // CONSTANTS
    // ==========================================

    /** Fixed internal game resolution — independent of window size (from Settings). */
    public static int GAME_WIDTH  = SettingsManager.gameResWidth;
    public static int GAME_HEIGHT = SettingsManager.gameResHeight;

    /** Default screen dimensions (initial window size, matches 16:9). */
    private static final int DEFAULT_WIDTH  = 768;
    private static final int DEFAULT_HEIGHT = 432;

    /** Server tick rate for broadcasting world snapshots (Hz). Shared with NetworkTransform. */
    private static final int SERVER_TICK_RATE = engine.GameConfig.DEFAULT_TICK_RATE;

    // ==========================================
    // STATE
    // ==========================================

    private JFrame frame;
    private GameCanvas canvas;
    private InputManager inputManager = new InputManager();
    private Camera camera = new Camera(DEFAULT_WIDTH, DEFAULT_HEIGHT);
    private CollisionSystem collisionSystem = new CollisionSystem();
    private GameLoop gameLoop;
    private Scene activeScene;
    private final boolean debugMode;
    private final transient FpsTracker fpsTracker = new FpsTracker();

    /** Server manager (non-null only when running in --server mode). */
    private ServerNetworkManager serverManager;

    /** Client manager (non-null only when running in --connect mode). */
    private ClientNetworkManager clientManager;

    /** True when running as a dedicated server (no window). */
    private boolean dedicatedServer = false;

    /** Background thread for the server's 20 Hz tick loop. */
    private Thread serverTickThread;

    // ==========================================
    // ENTRY POINT
    // ==========================================

    public static void main(String[] args) {
        // === Detect jpackage bundle root first ===
        // When launched via jpackage, the binary lives at <bundle>/bin/<name>
        // and the app resources are at <bundle>/lib/app/.
        String bundleAppDir = null;
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null) {
            // Resolve from <bundle>/bin/<name> -> <bundle>/lib/app/
            java.io.File binDir = new java.io.File(appPath).getParentFile();
            if (binDir != null) {
                java.io.File bundleDir = binDir.getParentFile();
                if (bundleDir != null) {
                    java.io.File libApp = new java.io.File(bundleDir, "lib/app");
                    if (libApp.isDirectory()) {
                        bundleAppDir = libApp.getAbsolutePath();
                    }
                }
            }
        }

        // === Load user settings (resolution, audio volumes, etc.) ===
        // Try the bundle's resource directory first (jpackage puts it in lib/app/),
        // then fall back to CWD for development and Windows export.
        if (bundleAppDir != null) {
            java.io.File bundleSettings = new java.io.File(bundleAppDir, "settings.properties");
            if (bundleSettings.isFile()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(bundleSettings)) {
                    java.util.Properties props = new java.util.Properties();
                    props.load(in);
                    // Apply loaded properties manually (avoid re-reading from CWD)
                    applySettingsFromProperties(props);
                } catch (java.io.IOException | NumberFormatException e) {
                    // Fall through to default load
                    SettingsManager.loadSettings();
                }
            } else {
                SettingsManager.loadSettings();
            }
        } else {
            SettingsManager.loadSettings();
        }

        // Re-sync GAME_WIDTH/GAME_HEIGHT from the loaded settings so the
        // exported game matches the resolution configured in Preferences.
        GAME_WIDTH  = SettingsManager.gameResWidth;
        GAME_HEIGHT = SettingsManager.gameResHeight;

        // === Parse CLI arguments ===
        String scenePath  = (bundleAppDir != null) ? bundleAppDir + "/scenes/DEMO_scene.json" : "scene.json";
        String assetsRoot = (bundleAppDir != null) ? bundleAppDir + "/assets" : "./assets";
        boolean debugMode = false;
        boolean serverMode = false;
        String connectAddress = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene":
                    if (i + 1 < args.length) scenePath = args[++i];
                    break;
                case "--assets":
                    if (i + 1 < args.length) assetsRoot = args[++i];
                    break;
                case "--debug":
                    debugMode = true;
                    break;
                case "--server":
                    serverMode = true;
                    break;
                case "--connect":
                    if (i + 1 < args.length) connectAddress = args[++i];
                    break;
                case "--help":
                case "-h":
                    printUsage();
                    return;
                default:
                    System.err.println("Unknown argument: " + args[i]);
                    printUsage();
                    System.exit(1);
            }
        }

        // === Configure asset paths for standalone mode ===
        final String resolvedAssets = assetsRoot;
        final String resolvedScene  = scenePath;
        final boolean resolvedDebug = debugMode;
        final boolean resolvedServer = serverMode;
        final String resolvedConnect = connectAddress;
        SettingsManager.configureForStandalone(resolvedAssets);

        if (resolvedServer) {
            // === Dedicated server mode (no window) ===
            runServerMode(resolvedScene);
        } else if (resolvedConnect != null) {
            // === Networked client mode (connect to server) ===
            final String connectAddr = resolvedConnect;
            SwingUtilities.invokeLater(() -> {
                StandalonePlayer player = new StandalonePlayer(resolvedScene, resolvedDebug);
                player.startWithClient(connectAddr);
            });
        } else {
            // === Regular standalone mode ===
            SwingUtilities.invokeLater(() -> {
                StandalonePlayer player = new StandalonePlayer(resolvedScene, resolvedDebug);
                player.start();
            });
        }
    }

    /**
     * Runs the game as a dedicated network server (headless, no window).
     * Loads the scene, starts the server, and runs a 20 Hz tick loop
     * that applies client inputs and broadcasts world snapshots.
     */
    private static void runServerMode(String scenePath) {
        System.out.println("[Server] Starting dedicated server...");

        Scene scene = Scene.loadScene(scenePath);
        if (scene == null) {
            System.err.println("FATAL: Could not load scene from: " + scenePath);
            System.exit(1);
        }

        // Initialize EngineContext so scripts can resolve it
        engine.CollisionSystem serverCollision = new CollisionSystem();
        EngineContext.initialize(serverCollision, scene);

        // Register the server-side component factory so that the server can
        // create HealthSystem, collider, and other placeholder components
        // on new player GameObjects without hardcoding user script class names.
        EngineContext.setServerSideComponentFactory(playerObj -> {
            // Add a HealthSystem so server-side EnemyAI contact damage works
            userScripts.HealthSystem health = new userScripts.HealthSystem();
            health.maxHealth = 100;
            health.invincibilityDuration = 0.5f;
            health.uiOffsetX = -30;
            health.uiOffsetY = -50;
            playerObj.Add_Script(health);

            // Add an InventorySystem so server-side UpgradePoint validation works.
            // Seeded with starting items (mirrors the client template) so the
            // upgrade mechanic can be exercised without a full loot flow yet.
            userScripts.InventorySystem inv = new userScripts.InventorySystem();
            inv.add("medicine", 3);
            inv.add("food", 2);
            playerObj.Add_Script(inv);

            // Add a collider so server-side EnemyAI can detect/block the player
            components.UIColliderComponent collider = new components.UIColliderComponent();
            collider.width = 50;
            collider.height = 50;
            collider.offsetX = -25;
            collider.offsetY = -25;
            collider.showDebug = false;
            collider.isTrigger = false;
            collider.shouldApplyForShadows = false;
            playerObj.Add_Script(collider);
        });

        // Strip all client-local (unsynced) components from the scene
        // (Tilemap registration happens automatically each tick via SceneUpdater.updateFrame)
        // so the headless server only runs server-authoritative scripts
        ServerNetworkManager server = new ServerNetworkManager();
        try {
            server.start();
        } catch (java.io.IOException e) {
            System.err.println("FATAL: Could not start server: " + e.getMessage());
            System.exit(1);
        }
        server.stripUnsyncedComponentsFromScene(scene);

        System.out.println("[Server] Stripped unsynced (client-local) components from scene.");

        EngineContext.setServerNetwork(server);

        System.out.println("[Server] Listening for clients on port " + engine.GameConfig.DEFAULT_PORT);

        // Track tick count for periodic re-stripping of the scene
        final long RE_STRIP_INTERVAL = 200; // re-strip every 200 ticks (~10 seconds at 20 Hz)
        long tickCount = 0;

        // Run the server tick loop at the configured rate
        final long TICK_INTERVAL_NS = 1_000_000_000L / SERVER_TICK_RATE;
        long lastTick = System.nanoTime();

        while (true) {
            long now = System.nanoTime();
            long elapsed = now - lastTick;

            if (elapsed >= TICK_INTERVAL_NS) {
                lastTick = now;
                serverTick(server, scene, serverCollision);

                // Periodically re-strip unsynced components from the scene.
                // New player objects created via processPendingSpawns are already
                // stripped per-spawn (see Bug 3 fix), but this periodic pass catches
                // any other dynamically-added objects that may carry client-local components.
                tickCount++;
                if (tickCount % RE_STRIP_INTERVAL == 0) {
                    server.stripUnsyncedComponentsFromScene(scene);
                }
            } else {
                // Yield to avoid busy-waiting
                long sleepNs = TICK_INTERVAL_NS - elapsed - 200_000;
                if (sleepNs > 0) {
                    try {
                        Thread.sleep(sleepNs / 1_000_000, (int) (sleepNs % 1_000_000));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }

    /**
     * Executes one server tick: delegates to {@link ServerNetworkManager#serverTick}.
     * The global time provider is resolved from the scene by scanning for any
     * component that implements {@link engine.ITimeProvider}, so the engine has
     * no compile-time dependency on any user script.
     */
    private static void serverTick(ServerNetworkManager server, Scene scene, CollisionSystem collSys) {
        // Set delta time so scripts like EnemyAI can use EngineContext.getDeltaSec()
        // to advance timers. The server ticks at 20 Hz, so delta = 1/20 = 0.05s.
        EngineContext.setDeltaSec(1.0f / GameConfig.DEFAULT_TICK_RATE);

        // Provide the global time via a callback that finds any ITimeProvider
        // component each tick. The engine has no direct dependency on DayNightCycle.
        server.serverTick(scene, () -> {
            for (GameObject go : scene.GetGameObjects()) {
                for (engine.ScriptObject script : go.getGameObjectScripts()) {
                    if (script instanceof engine.ITimeProvider) {
                        return ((engine.ITimeProvider) script).getTime();
                    }
                }
            }
            return null; // no ITimeProvider in scene
        }, () -> {
            if (collSys != null) {
                SceneUpdater.updateFrame(collSys, scene);
            }
        });
    }

    // ==========================================
    // SETTINGS HELPERS
    // ==========================================

    /**
     * Applies settings from a Properties object to SettingsManager static fields,
     * mirroring what {@link SettingsManager#loadSettings()} does.
     * This avoids re-reading from a file when the properties are already loaded.
     */
    private static void applySettingsFromProperties(java.util.Properties props) {
        SettingsManager.masterVolume = Float.parseFloat(props.getProperty("masterVolume", "1.0"));
        SettingsManager.sfxVolume = Float.parseFloat(props.getProperty("sfxVolume", "1.0"));
        SettingsManager.musicVolume = Float.parseFloat(props.getProperty("musicVolume", "1.0"));
        SettingsManager.windowWidth = Integer.parseInt(props.getProperty("windowWidth", "1280"));
        SettingsManager.windowHeight = Integer.parseInt(props.getProperty("windowHeight", "720"));
        SettingsManager.globalScale = Float.parseFloat(props.getProperty("globalScale", "1.0"));
        SettingsManager.baseFontSize = Integer.parseInt(props.getProperty("baseFontSize", "12"));
        SettingsManager.isMaximized = Boolean.parseBoolean(props.getProperty("isMaximized", "false"));
        SettingsManager.gameResWidth = Integer.parseInt(props.getProperty("gameResWidth", "768"));
        SettingsManager.gameResHeight = Integer.parseInt(props.getProperty("gameResHeight", "432"));
    }

    private static void printUsage() {
        System.out.println("Usage: StandalonePlayer [options]");
        System.out.println("  --scene <path>         Path to scene JSON file   (default: scene.json)");
        System.out.println("  --assets <dir>          Base assets directory     (default: ./assets)");
        System.out.println("  --debug                 Enable debug HUD overlay  (default: off)");
        System.out.println("  --server                Run as dedicated server   (no window)");
        System.out.println("  --connect <host:port>   Connect to game server    (e.g. 127.0.0.1:5455)");
        System.out.println("  --help, -h              Show this help message");
    }

    // ==========================================
    // CONSTRUCTION (client / standalone)
    // ==========================================

    public StandalonePlayer(String scenePath, boolean debug) {
        this.debugMode = debug;

        // --- Load the scene ---
        activeScene = Scene.loadScene(scenePath);
        if (activeScene == null) {
            System.err.println("FATAL: Could not load scene from: " + scenePath);
            System.exit(1);
            return;
        }

        // --- Build the window ---
        frame = new JFrame("Rimach Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setResizable(true);

        canvas = new GameCanvas();
        frame.add(canvas);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        // Register global camera, input manager, and collision system so
        // components and LightSystem can access them via static getters.
        Camera.setCurrent(camera);
        InputManager.setCurrent(inputManager);
        LightSystem.setCollisionSystem(collisionSystem);
    }

    // ==========================================
    // LIFE CYCLE — STANDALONE (no networking)
    // ==========================================

    public void start() {
        if (gameLoop != null && gameLoop.isRunning()) return;

        // Expose this player's collision system and scene to the engine layer
        EngineContext.initialize(collisionSystem, activeScene);

        fpsTracker.reset();

        gameLoop = GameLoopRunner.startSimple(
            camera, collisionSystem, activeScene, inputManager, canvas::repaint);
    }

    public void stop() {
        fpsTracker.reset();
        GameLoopRunner.stop(gameLoop, () -> gameLoop = null);
        if (clientManager != null) {
            clientManager.disconnect();
            clientManager = null;
        }
        if (serverManager != null) {
            serverManager.stop();
            serverManager = null;
        }
    }

    // ==========================================
    // LIFE CYCLE — NETWORKED CLIENT
    // ==========================================

    /**
     * Starts the game loop as a networked client.
     * Connects to the given server address and begins draining snapshots
     * each frame via the engine's tick callback.
     */
    public void startWithClient(String connectAddress) {
        // Parse host:port
        String host = "127.0.0.1";
        int port = engine.GameConfig.DEFAULT_PORT;
        int colonIdx = connectAddress.lastIndexOf(':');
        if (colonIdx > 0) {
            host = connectAddress.substring(0, colonIdx);
            try {
                port = Integer.parseInt(connectAddress.substring(colonIdx + 1));
            } catch (NumberFormatException e) {
                System.err.println("Invalid port in --connect argument: " + connectAddress);
                System.exit(1);
            }
        } else {
            host = connectAddress;
        }

        // Create and connect the client
        clientManager = new ClientNetworkManager();
        boolean connected = clientManager.connect(host, port);
        if (!connected) {
            System.err.println("FATAL: Could not connect to " + host + ":" + port);
            System.exit(1);
        }

        EngineContext.setClientNetwork(clientManager);

        // 1. Strip remote PLAYER objects from the scene (delegated to ClientNetworkManager).
        //    Objects with netId >= PacketBuffer.THRESHOLD_PREASSIGNED (like the enemy with netId=1000)
        //    are kept. Remote player objects (netId 1..THRESHOLD_PREASSIGNED-1) are
        //    removed and re-spawned by applySnapshotsToScene with cloned components.
        ClientNetworkManager.stripRemotePlayerObjects(activeScene);

        // 2. Mark server-authoritative (synced) components as remote proxies on pre-assigned
        //    entities (netId >= THRESHOLD_PREASSIGNED) so server-driven AI (e.g. EnemyAI) does
        //    not run locally on the client. Components remain on the client to receive
        //    COMPONENT_STATE packets, but their Update/FixedUpdate/EarlyUpdate/LateUpdate
        //    are skipped by the engine loops.
        ClientNetworkManager.markPreAssignedSyncedComponents(activeScene);

        // 3. Assign netId to the local player's NetworkIdentity
        for (GameObject go : activeScene.GetGameObjects()) {
            engine.net.NetworkIdentity ni = go.GetComponent(engine.net.NetworkIdentity.class);
            if (ni != null && ni.isLocalPlayer) {
                ni.netId = clientManager.getAssignedNetId();
                System.out.println("[Client] Local player '" + go.Get_GameObjectName() + "' assigned netId " + ni.netId);
                break;
            }
        }

        // Expose this player's collision system and scene to the engine layer
        EngineContext.initialize(collisionSystem, activeScene);

        fpsTracker.reset();

        // Start the game loop with a modified tick that also drains snapshots
        gameLoop = startClientLoop(canvas::repaint);
    }

    /**
     * Creates a GameLoop that runs the standard tick plus a network snapshot
     * drain at the end of every frame.
     */
    private GameLoop startClientLoop(Runnable renderRequest) {
        engine.ParticleEmitter.startBackgroundThread();

        // Track last ping time for the periodic ping sender
        final long[] lastPingTimeMs = { 0L };
        final long PING_INTERVAL_MS = 500L;

        GameLoop loop = new GameLoop(dt -> {
            // Send a periodic ping every PING_INTERVAL_MS to measure RTT
            long nowMs = System.currentTimeMillis();
            if (clientManager != null && clientManager.isConnected()
                    && nowMs - lastPingTimeMs[0] >= PING_INTERVAL_MS) {
                lastPingTimeMs[0] = nowMs;
                clientManager.sendPing();
            }

            // Standard tick
            GameLoopRunner.tick(dt, camera, collisionSystem, activeScene, inputManager);

            // === Auto-send local player input to server ===
            if (clientManager != null && clientManager.isConnected() && inputManager != null) {
                for (GameObject go : activeScene.GetGameObjects()) {
                    engine.net.NetworkIdentity ni = go.GetComponent(engine.net.NetworkIdentity.class);
                    if (ni != null && ni.isLocalPlayer) {
                        clientManager.sendClientInput(
                            go.getGameObject_XPos(),
                            go.getGameObject_YPos(),
                            inputManager.getKeyMask(),
                            inputManager.getMouseMask(),
                            inputManager.getMouseX(),
                            inputManager.getMouseY()
                        );
                        break;
                    }
                }
            }

            // === Drain network snapshots (positions) ===
            if (clientManager != null && clientManager.isConnected()) {
                clientManager.applySnapshotsToScene(activeScene);
            }

            // === Drain component state packets (field-level sync) ===
            if (clientManager != null && clientManager.isConnected()) {
                clientManager.applyComponentStatesToScene(activeScene);
            }
        });

        loop.start(() -> {
            renderRequest.run();
        });

        return loop;
    }

    // ==========================================
    // CANVAS — the rendering surface
    // ==========================================

    private class GameCanvas extends JPanel {
        private static final long serialVersionUID = 1L;

        private final transient java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

        /** Off-screen buffer rendered at fixed game resolution, then scaled to panel. */
        private transient BufferedImage gameBuffer;

        GameCanvas() {
            setBackground(Color.BLACK);
            setFocusable(true);
            setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));

            addKeyListener(inputManager);

            // Wrap mouse listeners to convert screen coords → game coords
            addMouseListener(wrapMouseListener(inputManager));
            addMouseMotionListener(wrapMouseMotionListener(inputManager));
        }

        // ==========================================
        // MOUSE — Screen-to-game coordinate conversion
        // ==========================================

        private float pixelScaleX = 1f;
        private float pixelScaleY = 1f;

        private java.awt.event.MouseListener wrapMouseListener(
                final java.awt.event.MouseListener target) {
            return new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    target.mousePressed(convertMouseEvent(e));
                }
                @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                    target.mouseReleased(convertMouseEvent(e));
                }
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    target.mouseClicked(convertMouseEvent(e));
                }
                @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                    target.mouseEntered(convertMouseEvent(e));
                }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    target.mouseExited(convertMouseEvent(e));
                }
                private java.awt.event.MouseEvent convertMouseEvent(java.awt.event.MouseEvent e) {
                    int gx = screenToGameX(e.getX());
                    int gy = screenToGameY(e.getY());
                    return new java.awt.event.MouseEvent(
                        (java.awt.Component) e.getSource(), e.getID(), e.getWhen(),
                        e.getModifiersEx(), gx, gy, e.getClickCount(),
                        e.isPopupTrigger(), e.getButton());
                }
            };
        }

        private java.awt.event.MouseMotionListener wrapMouseMotionListener(
                final java.awt.event.MouseMotionListener target) {
            return new java.awt.event.MouseAdapter() {
                @Override public void mouseMoved(java.awt.event.MouseEvent e) {
                    target.mouseMoved(convertMouseEvent(e));
                }
                @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                    target.mouseDragged(convertMouseEvent(e));
                }
                private java.awt.event.MouseEvent convertMouseEvent(java.awt.event.MouseEvent e) {
                    int gx = screenToGameX(e.getX());
                    int gy = screenToGameY(e.getY());
                    return new java.awt.event.MouseEvent(
                        (java.awt.Component) e.getSource(), e.getID(), e.getWhen(),
                        e.getModifiersEx(), gx, gy, e.getClickCount(),
                        e.isPopupTrigger(), e.getButton());
                }
            };
        }

        private int screenToGameX(int screenX) {
            int pw = getWidth();
            int drawW = Math.round(GAME_WIDTH * pixelScaleX);
            int offsetX = (pw - drawW) / 2;
            int inDrawX = screenX - offsetX;
            if (inDrawX < 0) inDrawX = 0;
            if (inDrawX >= drawW) inDrawX = drawW - 1;
            return Math.round(inDrawX / pixelScaleX);
        }

        private int screenToGameY(int screenY) {
            int ph = getHeight();
            int drawH = Math.round(GAME_HEIGHT * pixelScaleY);
            int offsetY = (ph - drawH) / 2;
            int inDrawY = screenY - offsetY;
            if (inDrawY < 0) inDrawY = 0;
            if (inDrawY >= drawH) inDrawY = drawH - 1;
            return Math.round(inDrawY / pixelScaleY);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            if (activeScene == null || activeScene.GetGameObjects() == null) return;

            int panelW = getWidth();
            int panelH = getHeight();
            if (panelW <= 0 || panelH <= 0) return;

            // --- Letterboxed draw rect (maintain 16:9) ---
            float gameAspect = (float) GAME_WIDTH / GAME_HEIGHT;
            float panelAspect = (float) panelW / panelH;

            int drawW, drawH, drawX, drawY;
            if (panelAspect > gameAspect) {
                drawH = panelH;
                drawW = Math.round(drawH * gameAspect);
                drawX = (panelW - drawW) / 2;
                drawY = 0;
            } else {
                drawW = panelW;
                drawH = Math.round(drawW / gameAspect);
                drawX = 0;
                drawY = (panelH - drawH) / 2;
            }

            pixelScaleX = (float) drawW / GAME_WIDTH;
            pixelScaleY = (float) drawH / GAME_HEIGHT;

            // --- Ensure off-screen buffer ---
            if (gameBuffer == null || gameBuffer.getWidth() != GAME_WIDTH
                                   || gameBuffer.getHeight() != GAME_HEIGHT) {
                gameBuffer = new BufferedImage(GAME_WIDTH, GAME_HEIGHT, BufferedImage.TYPE_INT_ARGB);
            }

            // --- Render into fixed-resolution buffer ---
            Graphics2D bg = gameBuffer.createGraphics();
            try {
                bg.setBackground(Color.BLACK);
                bg.clearRect(0, 0, GAME_WIDTH, GAME_HEIGHT);

                camera.setViewportSize(GAME_WIDTH, GAME_HEIGHT);

                SceneRenderer.renderScene(bg, camera, activeScene, flatList, true);

                LightSystem.render(bg, GAME_WIDTH, GAME_HEIGHT, camera);
            } finally {
                bg.dispose();
            }

            // --- Scale buffer to panel with nearest-neighbor ---
            Graphics2D g2 = (Graphics2D) g;
            Object oldAA = g2.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            Object oldInterp = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

            g2.setColor(Color.BLACK);
            g2.fillRect(0, 0, panelW, panelH);

            g2.drawImage(gameBuffer, drawX, drawY, drawW, drawH, null);

            if (oldAA != null) g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
            if (oldInterp != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);

            // Render debug HUD overlay directly on panel (screen space, above the scaled buffer)
            fpsTracker.recordFrame();
            if (debugMode) {
                DebugOverlay.render(g2, fpsTracker, gameLoop);
            }

            // Survival HUD — same post-blit panel-space system as DebugOverlay:
            // crisp at every window resolution, anchored/clamped inside the
            // letterboxed camera-view rect. Uses the same view rect (drawX/drawY/
            // drawW/drawH) the debug overlay's fixed-pixel font renders against.
            // The scene is passed explicitly (the same one being drawn) so the
            // HUD instance the inspector edits is exactly the one rendered.
            userScripts.SurvivalHUDScript.renderScreenSpace(
                    activeScene, g2, drawX, drawY, drawW, drawH);
        }
    }
}
