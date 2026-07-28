package main;

import engine.net.NetworkedGameClient;
import engine.net.NetPacket;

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
import engine.FpsTracker;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.Scene;
import engine.SceneRenderer;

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

    /** Network client, non-null when --connect was used. */
    private NetworkedGameClient netClient;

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
        String connectTo  = null;  // e.g. "localhost:54555"
        String playerName = "Player";
        String prefabName = "Player";
        boolean debugMode = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene":
                    if (i + 1 < args.length) scenePath = args[++i];
                    break;
                case "--assets":
                    if (i + 1 < args.length) assetsRoot = args[++i];
                    break;
                case "--connect":
                    if (i + 1 < args.length) connectTo = args[++i];
                    break;
                case "--name":
                    if (i + 1 < args.length) playerName = args[++i];
                    break;
                case "--prefab":
                    if (i + 1 < args.length) prefabName = args[++i];
                    break;
                case "--debug":
                    debugMode = true;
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
        final String resolvedConnect = connectTo;
        final String resolvedName = playerName;
        final String resolvedPrefab = prefabName;
        SettingsManager.configureForStandalone(resolvedAssets);

        // === Launch on the EDT ===
        SwingUtilities.invokeLater(() -> {
            StandalonePlayer player = new StandalonePlayer(resolvedScene, resolvedDebug);
            if (resolvedConnect != null) {
                player.connectToServer(resolvedConnect, resolvedName, resolvedPrefab);
            }
            player.start();
        });
    }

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
        System.out.println("  --scene <path>     Path to scene JSON file  (default: scene.json)");
        System.out.println("  --assets <dir>     Base assets directory     (default: ./assets)");
        System.out.println("  --connect <host:port>  Connect to multiplayer server");
        System.out.println("  --name <name>      Player name for multiplayer (default: Player)");
        System.out.println("  --prefab <name>    Prefab name for player entity (default: Player)");
        System.out.println("  --debug            Enable debug HUD overlay  (default: off)");
        System.out.println("  --help, -h         Show this help message");
    }

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    public StandalonePlayer(String scenePath, boolean debug) {
        this.debugMode = debug;

        // --- Load the scene ---
        activeScene = Scene.loadScene(scenePath);
        if (activeScene == null) {
            System.err.println("FATAL: Could not load scene from: " + scenePath);
            System.exit(1);
            return; // unreachable but keeps the compiler happy
        }

        // --- Build the window ---
        // Use a fixed default size (not maximized) to match the editor's resolution,
        // avoiding the performance penalty of rendering at full monitor resolution.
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
    // NETWORKING
    // ==========================================

    /**
     * Connects to a multiplayer server on a background thread.
     * Updates the window title once connected.
     */
    private void connectToServer(String hostPort, String playerName, String prefabName) {
        String[] parts = hostPort.split(":");
        String host = parts[0];
        int port = parts.length > 1 ? Integer.parseInt(parts[1]) : 54555;

        netClient = new NetworkedGameClient(host, port, playerName, prefabName, activeScene);

        new Thread(() -> {
            System.out.println("[StandalonePlayer] Connecting to " + host + ":" + port + " ...");
            boolean ok = netClient.connect();
            if (ok) {
                System.out.println("[StandalonePlayer] Connected! clientId=" + netClient.getClientId());
                SwingUtilities.invokeLater(() ->
                    frame.setTitle("Rimach Game — " + playerName + " (connected)"));
            } else {
                System.err.println("[StandalonePlayer] Failed to connect to server.");
                SwingUtilities.invokeLater(() ->
                    frame.setTitle("Rimach Game — DISCONNECTED"));
            }
        }, "Net-Connect").start();
    }

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    public void start() {
        if (gameLoop != null && gameLoop.isRunning()) return;

        // Expose this player's collision system and scene to the engine layer
        // so every script (user or native) resolves them via EngineContext.
        engine.EngineContext.initialize(collisionSystem, activeScene);

        fpsTracker.reset();

        // If connected to a server, use a custom tick that sends input each frame
        if (netClient != null) {
            gameLoop = new GameLoop(dt -> {
                GameLoopRunner.tick(dt, camera, collisionSystem, activeScene, inputManager);
                sendInputToServer();
            });
            gameLoop.start(canvas::repaint);
        } else {
            gameLoop = GameLoopRunner.startSimple(
                camera, collisionSystem, activeScene, inputManager, canvas::repaint);
        }
    }

    /** Sends the current input state to the connected server. */
    private void sendInputToServer() {
        if (netClient == null || !netClient.isInGame()) return;
        netClient.sendInput(
            getKeysDownArray(),
            getMouseDownArray(),
            inputManager.getMouseX(),
            inputManager.getMouseY());
    }

    /**
     * Converts the InputManager's pressed-key set to a boolean array
     * indexed by {@link java.awt.event.KeyEvent} key codes.
     * The array is sized to cover VK_A through VK_Z (65-90) plus modifiers.
     */
    private static boolean[] getKeysDownArray() {
        InputManager im = InputManager.getCurrent();
        if (im == null) return new boolean[256];
        boolean[] arr = new boolean[256];
        // Use reflection to access pressedKeys — InputManager uses a Set<Integer>
        // We can only check via isKeyDown. Scan common key codes.
        for (int kc = 0; kc < 256; kc++) {
            arr[kc] = im.isKeyDown(kc);
        }
        return arr;
    }

    /**
     * Converts the InputManager's pressed-mouse set to a boolean array
     * indexed by {@link java.awt.event.MouseEvent} button codes (1-3).
     */
    private static boolean[] getMouseDownArray() {
        InputManager im = InputManager.getCurrent();
        if (im == null) return new boolean[4];
        boolean[] arr = new boolean[4];
        for (int btn = 1; btn <= 3; btn++) {
            arr[btn] = im.isMouseDown(btn);
        }
        return arr;
    }

    public void stop() {
        if (netClient != null) {
            netClient.disconnect();
            netClient = null;
        }
        fpsTracker.reset();
        GameLoopRunner.stop(gameLoop, () -> gameLoop = null);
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
        }
    }
}