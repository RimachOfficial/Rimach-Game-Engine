package engine;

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
}