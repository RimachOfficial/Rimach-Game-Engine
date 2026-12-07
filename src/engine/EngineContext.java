package engine;

import java.util.function.Consumer;
import engine.net.ClientNetworkManager;
import engine.net.ServerNetworkManager;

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

    /** Network client (null when not in client mode). */
    private static ClientNetworkManager clientNetwork;

    /** Network server (null when not in server mode). */
    private static ServerNetworkManager serverNetwork;

    /** Frame delta time in seconds, set each tick by the game loop. */
    private static float deltaSec = 1f / 60f;

    /**
     * Factory for creating server-side placeholder components on newly
     * spawned player GameObjects. Set by the launcher (StandalonePlayer
     * or GamePanel) so that {@link ServerNetworkManager} never needs to
     * hardcode references to user script classes.
     * <p>
     * The consumer receives the newly created GameObject and must add
     * all required server-side components (e.g. a health script, collider).
     * </p>
     */
    private static Consumer<GameObject> serverSideComponentFactory;

    /**
     * Held while the scene is updated and while it is drawn, so a frame never
     * sees a half-finished update (for example an object list that is being
     * added to). Game loop ticks, the server tick and scene rendering take it.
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

    // ==========================================
    // NETWORK ACCESSORS
    // ==========================================

    /** Sets the network client. Call before starting the game loop. */
    public static void setClientNetwork(ClientNetworkManager net) {
        clientNetwork = net;
    }

    /** Returns the network client, or null if not in client mode. */
    public static ClientNetworkManager getClientNetwork() {
        return clientNetwork;
    }

    /** Sets the network server. Call before starting the game loop. */
    public static void setServerNetwork(ServerNetworkManager net) {
        serverNetwork = net;
    }

    /** Returns the network server, or null if not in server mode. */
    public static ServerNetworkManager getServerNetwork() {
        return serverNetwork;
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

    // ==========================================
    // SERVER-SIDE COMPONENT FACTORY
    // ==========================================

    /**
     * Sets a factory that adds server-side placeholder components to newly
     * spawned player {@link GameObject}s. The launcher (StandalonePlayer or
     * GamePanel) registers a callback that creates the required components
     * so that {@link ServerNetworkManager} never needs to hardcode
     * references to user script classes.
     *
     * @param factory a consumer that receives a {@link GameObject} and adds
     *                all required server-side components (health script, collider, etc.)
     */
    public static void setServerSideComponentFactory(Consumer<GameObject> factory) {
        serverSideComponentFactory = factory;
    }

    /**
     * Returns the server-side component factory, or null if none has been set.
     */
    public static Consumer<GameObject> getServerSideComponentFactory() {
        return serverSideComponentFactory;
    }

}
