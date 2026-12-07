package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.CollisionSystem;
import engine.DebugOverlay;
import engine.EngineContext;
import engine.FpsTracker;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.Scene;
import engine.SceneLoader;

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
 *       --scene scenes/level1_scene.json \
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
    private Camera camera = new Camera(engine.EngineSettings.designWidth, engine.EngineSettings.designHeight);
    private CollisionSystem collisionSystem = new CollisionSystem();
    private GameLoop gameLoop;
    /** The scene being played; a scene loaded during play replaces it between frames. */
    private volatile Scene activeScene;
    private final boolean debugMode;
    private final transient FpsTracker fpsTracker = new FpsTracker();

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
                    // Apply loaded properties (avoid re-reading from CWD)
                    applySettings(props);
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
        String scenePath  = (bundleAppDir != null) ? defaultBundleScene(new java.io.File(bundleAppDir)) : "scene.json";
        String assetsRoot = (bundleAppDir != null) ? bundleAppDir + "/assets" : "./assets";
        boolean debugMode = false;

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
        engine.EngineSettings.configureForStandalone(resolvedAssets);
        // A standalone game plays the scripts it was built with, never an old copy the editor compiled into bin/
        engine.ScriptObjectAdapter.setScriptClassDir("");

        SwingUtilities.invokeLater(() -> {
            StandalonePlayer player = new StandalonePlayer(resolvedScene, resolvedDebug);
            player.start();
        });
    }

    /**
     * The scene an exported game plays when it is started without {@code --scene}:
     * the first {@code *_scene.json} in the bundle's {@code scenes/} folder, by name,
     * or {@code scenes/scene.json} when there is none.
     */
    public static String defaultBundleScene(java.io.File appDir) {
        java.io.File scenes = new java.io.File(appDir, "scenes");
        java.io.File[] found = scenes.listFiles((d, n) -> n.endsWith("_scene.json"));
        if (found == null || found.length == 0) return new java.io.File(scenes, "scene.json").getPath();
        java.util.Arrays.sort(found);
        return found[0].getPath();
    }

    // ==========================================
    // SETTINGS HELPERS
    // ==========================================

    /**
     * Applies an exported game's settings (resolution, volumes, frame pacing),
     * the same way the editor loads them.
     *
     * @param props the game's loaded settings.properties
     */
    public static void applySettings(java.util.Properties props) {
        SettingsManager.applyFrom(props);
    }

    private static void printUsage() {
        System.out.println("Usage: StandalonePlayer [options]");
        System.out.println("  --scene <path>         Path to scene JSON file   (default: scene.json)");
        System.out.println("  --assets <dir>          Base assets directory     (default: ./assets)");
        System.out.println("  --debug                 Enable debug HUD overlay  (default: off)");
        System.out.println("  --help, -h              Show this help message");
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
    // LIFE CYCLE
    // ==========================================

    public void start() {
        if (gameLoop != null && gameLoop.isRunning()) return;

        // Expose this player's collision system and scene to the engine layer
        EngineContext.initialize(collisionSystem, activeScene);

        fpsTracker.reset();
        SceneLoader.setHost(scene -> activeScene = scene);

        gameLoop = GameLoopRunner.startSimple(
            camera, collisionSystem, activeScene, inputManager, canvas::repaint);
    }

    public void stop() {
        fpsTracker.reset();
        GameLoopRunner.stop(gameLoop, () -> gameLoop = null);
    }

    // ==========================================
    // CANVAS — the rendering surface
    // ==========================================

    private class GameCanvas extends JPanel {
        private static final long serialVersionUID = 1L;

        private final transient java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();

        /** Draws the game at the render resolution and fits it into this canvas. */
        private final transient engine.GameView gameView =
            new engine.GameView(engine.EngineSettings.designWidth, engine.EngineSettings.designHeight);

        GameCanvas() {
            setBackground(Color.BLACK);
            setFocusable(true);
            setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));

            addKeyListener(inputManager);
            addMouseWheelListener(inputManager);
            setFocusTraversalKeysEnabled(false);   // Tab reaches the game (text input completion)

            // Wrap mouse listeners to convert screen coords → game coords
            addMouseListener(wrapMouseListener(inputManager));
            addMouseMotionListener(wrapMouseMotionListener(inputManager));

            // Fit the game view to the canvas when it is resized (not every frame)
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent e) {
                    gameView.setPanelSize(getWidth(), getHeight());
                    repaint();
                }
            });
        }

        // ==========================================
        // MOUSE — Screen-to-game coordinate conversion
        // ==========================================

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

        /** A canvas x as a design x (the game pixels the mouse reports). */
        private int screenToGameX(int screenX) {
            return gameView.toDesignX(screenX);
        }

        /** A canvas y as a design y (the game pixels the mouse reports). */
        private int screenToGameY(int screenY) {
            return gameView.toDesignY(screenY);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            if (activeScene == null || activeScene.GetGameObjects() == null) return;

            // The fit is normally worked out on resize; this only catches the
            // first paint and a changed render resolution (no-ops when unchanged).
            gameView.setPanelSize(getWidth(), getHeight());
            gameView.setRenderSize(GAME_WIDTH, GAME_HEIGHT);
            if (gameView.getViewWidth() <= 0 || gameView.getViewHeight() <= 0) return;

            gameView.renderFrame(activeScene, camera, flatList, true);
            Graphics2D g2 = (Graphics2D) g;
            gameView.present(g2);
            int drawX = gameView.getViewX(), drawY = gameView.getViewY();
            int drawW = gameView.getViewWidth(), drawH = gameView.getViewHeight();

            // Render debug HUD overlay directly on panel (screen space, above the scaled buffer)
            fpsTracker.recordFrame();
            if (debugMode) {
                DebugOverlay.render(g2, fpsTracker, gameLoop);
            }

            // Screen-space HUDs (ScreenSpaceRenderer scripts) — same post-blit system as DebugOverlay:
            // crisp at every window resolution, anchored/clamped inside the
            // letterboxed camera-view rect. Uses the same view rect (drawX/drawY/
            // drawW/drawH) the debug overlay's fixed-pixel font renders against.
            // The scene is passed explicitly (the same one being drawn) so the
            // HUD instance the inspector edits is exactly the one rendered.
            engine.ScriptHooks.renderScreenSpace(
                    activeScene, g2, drawX, drawY, drawW, drawH);
        }
    }
}
