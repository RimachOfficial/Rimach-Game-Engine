package engine;

import java.util.function.Consumer;

/**
 * Static helper that encapsulates the common game-loop lifecycle shared by
 * {@code GamePanel} and {@code StandalonePlayer}.
 * <p>
 * Eliminates duplicated start/stop logic: each host creates a {@link GameLoop}
 * with the same tick body (push delta, set input manager, update camera, run
 * scene update, update timers and screen shake), then starts it with the same
 * pattern.
 * </p>
 */
public final class GameLoopRunner {

    private GameLoopRunner() {}

    /**
     * The standard tick callback that every game loop runs.
     * <p>
     * Pushes delta time to {@link EngineContext}, sets the active
     * {@link InputManager}, updates the camera, runs
     * {@link SceneUpdater#updateFrame} on the active scene, then updates
     * {@link TimerManager} and {@link ScreenShake}.
     * </p>
     *
     * @param dt              frame delta time in seconds
     * @param camera          the active camera
     * @param collisionSystem the collision system to pass to SceneUpdater
     * @param scene           the active scene to update
     * @param inputManager    the input manager to set as current (may be null)
     * @return the scene to play next frame: {@code scene}, or the scene a
     *         script asked {@link SceneLoader} to load during this frame
     */
    public static Scene tick(float dt, Camera camera, CollisionSystem collisionSystem,
                            Scene scene, InputManager inputManager) {
        java.util.concurrent.locks.ReentrantLock lock = EngineContext.getSceneLock();
        lock.lock();
        try {
            EngineContext.setDeltaSec(dt);
            if (inputManager != null) {
                InputManager.setCurrent(inputManager);
                inputManager.beginFrame();
            }
            camera.update();
            SceneUpdater.updateFrame(collisionSystem, scene);
            if (!EngineContext.isGamePaused()) {
                TimerManager.update();
                ScreenShake.update();
            }
            AudioManager.processPendingSFX();
            // A scene a script asked for replaces this one between frames
            return SceneLoader.applyPending(scene, collisionSystem);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Pauses or resumes a running game: the loop stops ticking and the particle
     * simulation freezes, while frames keep rendering.
     *
     * @param loop   the running loop (ignored if null)
     * @param paused true to pause, false to resume
     */
    public static void setPaused(GameLoop loop, boolean paused) {
        if (loop != null) {
            loop.setPaused(paused);
        }
        engine.particles.ParticleSimulator.setPaused(paused);
    }

    /**
     * Creates a new {@link GameLoop} with the standard tick body and starts it.
     * Also ensures the particle background thread is running.
     *
     * @param camera          the camera to update each tick
     * @param collisionSystem the collision system for scene updates
     * @param scene           the active scene
     * @param inputManager    the input manager to set as current each tick (may be null)
     * @param renderRequest   a Runnable that requests a repaint on the render target
     * @param fpsConsumer     receives the FPS value once per second (may be null)
     * @param editorPanel     an optional Runnable to mark the editor panel dirty (may be null)
     * @return the started GameLoop (never null, already running)
     */
    public static GameLoop start(Camera camera, CollisionSystem collisionSystem, Scene scene,
                                 InputManager inputManager,
                                 Runnable renderRequest, Consumer<Integer> fpsConsumer,
                                 Runnable editorPanel) {
        PlayerSpawning.prepareLocalPlay(scene);
        ScriptHooks.notifyPlayStarted(scene);
        ParticleEmitter.startBackgroundThread();
        ParallelRenderer.playStarted(camera, scene);

        // The scene being played; a scene load during play replaces it
        final Scene[] playing = { scene };
        GameLoop loop = new GameLoop(
            dt -> playing[0] = tick(dt, camera, collisionSystem, playing[0], inputManager));

        final GameLoop captured = loop;
        captured.start(() -> {
            renderRequest.run();
            if (fpsConsumer != null) {
                final int fps = captured.getFps();
                fpsConsumer.accept(fps);
            }
            if (editorPanel != null) {
                editorPanel.run();
            }
        });

        return loop;
    }

    /**
     * Creates and starts a game loop without FPS-reporting or editor-panel-marking
     * (suitable for {@code StandalonePlayer}).
     */
    public static GameLoop startSimple(Camera camera, CollisionSystem collisionSystem,
                                        Scene scene, InputManager inputManager,
                                        Runnable renderRequest) {
        return start(camera, collisionSystem, scene, inputManager,
                     renderRequest, null, null);
    }

    /**
     * Stops a game loop: stops the loop, clears particles, and provides a
     * cleanup callback for host-specific teardown.
     *
     * @param loop    the game loop to stop (may be null)
     * @param cleanup optional host-specific cleanup run after stopping
     */
    public static void stop(GameLoop loop, Runnable cleanup) {
        if (loop != null) {
            loop.stop();
        }
        SceneLoader.reset();
        EngineContext.setGamePaused(false);
        LightSystem.setAmbientLevel(1f);
        ParallelRenderer.playStopped();
        engine.particles.ParticleSimulator.setPaused(false);
        ParticleEmitter.clear();
        AudioManager.stopMusic();
        AudioManager.stopAllSFX();
        if (cleanup != null) {
            cleanup.run();
        }
    }
}