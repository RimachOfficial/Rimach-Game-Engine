package engine;

import engine.net.NetworkManager;

/**
 * Static context holding the runtime singletons for the engine.
 * <p>
 * Both the editor ({@code main.Main}) and standalone launcher
 * ({@code main.StandalonePlayer}) call {@link #initialize(CollisionSystem, Scene)}
 * after setting up their own instances. All engine-layer code, components,
 * and user scripts resolve their dependencies through this class instead of
 * coupling directly to the editor's {@code Main} class.
 * </p>
 *
 * <p>This guarantees that the same scripts work identically in the editor's
 * Game Preview tab and in a jpackage-exported native executable.</p>
 */
public final class EngineContext {

    private static CollisionSystem collisionSystem;
    private static Scene activeScene;
    private static boolean initialized = false;

    /** Frame delta time in seconds, set each tick by the game loop. */
    private static float deltaSec = 1f / 60f;

    private EngineContext() {}

    /**
     * Initialises the engine context with the given collision system and
     * active scene. Must be called once before any frame is updated.
     */
    public static void initialize(CollisionSystem cs, Scene scene) {
        collisionSystem = cs;
        activeScene = scene;
        initialized = true;
    }

    /** Returns the current collision system, or {@code null} if not initialised. */
    public static CollisionSystem getCollisionSystem() {
        return collisionSystem;
    }

    /** Returns the currently active scene, or {@code null}. */
    public static Scene getActiveScene() {
        return activeScene;
    }

    /** Returns {@code true} once {@link #initialize} has been called. */
    public static boolean isInitialized() {
        return initialized;
    }

    /**
     * Returns the frame delta time in seconds (time since the last tick).
     * Safe fallback of ~60 FPS if the game loop hasn't set it yet.
     */
    public static float getDeltaSec() {
        return deltaSec;
    }

    /**
     * Sets the frame delta time. Called once per tick by the game loop
     * (GamePanel and StandalonePlayer).
     */
    public static void setDeltaSec(float dt) {
        deltaSec = dt;
    }

    /**
     * Returns the NetworkManager singleton.
     * Can be called from any engine or user code to access network state.
     */
    public static NetworkManager getNetworkManager() {
        return NetworkManager.getInstance();
    }
}