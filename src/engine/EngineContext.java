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

    /** Frame delta time in seconds, set each tick by the game loop. */
    private static float deltaSec = 1f / 60f;

    /**
     * Held while the scene is updated and while it is drawn, so a frame never
     * sees a half-finished update (for example an object list that is being
     * added to). Game loop ticks and scene rendering take it.
     */
    private static final java.util.concurrent.locks.ReentrantLock sceneLock =
        new java.util.concurrent.locks.ReentrantLock();

    private EngineContext() {}

    /** The lock shared by scene updates and scene rendering. */
    public static java.util.concurrent.locks.ReentrantLock getSceneLock() {
        return sceneLock;
    }

    /**
     * Initialises the engine context with the given collision system and
     * active scene. Must be called once before any frame is updated.
     */
    public static void initialize(CollisionSystem cs, Scene scene) {
        collisionSystem = cs;
        activeScene = scene;
        initialized = true;
        // During play, a newly loaded scene gets its render thread count picked once
        ParallelRenderer.sceneLoaded(scene);
    }

    private static volatile boolean gamePaused = false;

    /**
     * Pauses or resumes the game from a script, say for a pause menu. While
     * paused, only scripts whose {@link ScriptObject#runsWhilePaused()} is true
     * are updated; game timers, screen shake and particles stand still.
     * Frames keep being drawn.
     *
     * @param paused true to pause, false to resume
     */
    public static void setGamePaused(boolean paused) {
        gamePaused = paused;
        engine.particles.ParticleSimulator.setPaused(paused);
    }

    /** @return {@code true} while a script has the game paused */
    public static boolean isGamePaused() {
        return gamePaused;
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
}
