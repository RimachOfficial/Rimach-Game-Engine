package main;

import java.awt.Color;
import java.awt.Dimension;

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

    /** Default screen dimensions (can be made configurable later). */
    private static final int DEFAULT_WIDTH  = 768;
    private static final int DEFAULT_HEIGHT = 576;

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

    // ==========================================
    // ENTRY POINT
    // ==========================================

    public static void main(String[] args) {
        // === Detect jpackage bundle root ===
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

        // === Parse CLI arguments ===
        String scenePath  = (bundleAppDir != null) ? bundleAppDir + "/scenes/DEMO_scene.json" : "scene.json";
        String assetsRoot = (bundleAppDir != null) ? bundleAppDir + "/assets" : "./assets";
        boolean debugMode = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene":
                    if (i + 1 < args.length) {
                        scenePath = args[++i];
                    }
                    break;
                case "--assets":
                    if (i + 1 < args.length) {
                        assetsRoot = args[++i];
                    }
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
        SettingsManager.configureForStandalone(resolvedAssets);

        // === Launch on the EDT ===
        SwingUtilities.invokeLater(() -> {
            StandalonePlayer player = new StandalonePlayer(resolvedScene, resolvedDebug);
            player.start();
        });
    }

    private static void printUsage() {
        System.out.println("Usage: StandalonePlayer [options]");
        System.out.println("  --scene <path>   Path to scene JSON file  (default: scene.json)");
        System.out.println("  --assets <dir>   Base assets directory     (default: ./assets)");
        System.out.println("  --debug          Enable debug HUD overlay  (default: off)");
        System.out.println("  --help, -h       Show this help message");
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
    // LIFE CYCLE
    // ==========================================

    public void start() {
        if (gameLoop != null && gameLoop.isRunning()) return;

        // Expose this player's collision system and scene to the engine layer
        // so every script (user or native) resolves them via EngineContext.
        engine.EngineContext.initialize(collisionSystem, activeScene);

        fpsTracker.reset();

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

        GameCanvas() {
            setBackground(Color.BLACK);
            setFocusable(true);
            setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));

            addKeyListener(inputManager);
            addMouseListener(inputManager);
            addMouseMotionListener(inputManager);
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            if (activeScene == null || activeScene.GetGameObjects() == null) return;

            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;

            // Update viewport to match actual canvas size (handles resize)
            camera.setViewportSize(getWidth(), getHeight());

            SceneRenderer.renderScene(g2, camera, activeScene, flatList, true);

            // -- Darkness overlay with dynamic lights --
            // Lights self-register via LightComponent.Render() during SceneRenderer.renderScene().
            LightSystem.render(g2, getWidth(), getHeight(), camera);

            // Record this completed frame for real FPS tracking (standalone version)
            fpsTracker.recordFrame();

            // Render debug HUD overlay if in debug mode
            if (debugMode) {
                DebugOverlay.render(g2, fpsTracker, gameLoop);
            }
        }
    }
}