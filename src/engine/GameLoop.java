package engine;

/**
 * A reusable fixed-timestep game loop that owns timing, FPS tracking,
 * and thread lifecycle.
 * <p>
 * Separates the "how to run a game loop" from the "what to update each frame",
 * eliminating the duplicated loop logic between {@code GamePanel} and
 * {@code GamePreviewWindow}.
 * </p>
 * 
 * <p>Usage:
 * <pre>{@code
 * GameLoop loop = new GameLoop(deltaSec -> {
 *     camera.update(deltaSec);
 *     updateEachObject();
 *     TimerManager.update(deltaSec);
 *     ScreenShake.update(deltaSec);
 * });
 * 
 * loop.start(this::repaint);  // render callback for Swing EDT
 * ...
 * loop.stop();
 * }</pre>
 * </p>
 */
public class GameLoop {

    /** Target tick rate (updates per second). */
    private static final double TARGET_TICK_RATE = 60.0;
    private static final double NS_PER_TICK = 1000000000.0 / TARGET_TICK_RATE;

    /** The update callback receives deltaSec each tick. */
    @FunctionalInterface
    public interface TickCallback {
        void onTick(float deltaSec);
    }

    // ==========================================
    // STATE
    // ==========================================

    private final TickCallback updateCallback;
    private volatile boolean running = false;
    private Thread thread;

    // FPS tracking
    private volatile int currentFps = 0;
    private int frameCount = 0;
    private long fpsTimer = 0;

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    /**
     * Creates a game loop that calls {@code onTick} at a fixed 60 Hz rate.
     *
     * @param onTick the update callback invoked each tick with deltaSec
     */
    public GameLoop(TickCallback onTick) {
        if (onTick == null) {
            throw new IllegalArgumentException("onTick callback must not be null");
        }
        this.updateCallback = onTick;
    }

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    /**
     * Starts the game loop on a new daemon thread.
     * The {@code renderRequest} callback is invoked on the game thread;
     * implementations should use {@code SwingUtilities.invokeLater(renderRequest)}
     * if the render target is Swing-based.
     *
     * @param renderRequest a Runnable that requests a repaint
     */
    public void start(Runnable renderRequest) {
        if (running) return;
        running = true;
        thread = new Thread(() -> runLoop(renderRequest), "GameLoop");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Stops the game loop and cancels all pending timers.
     * Safe to call multiple times.
     */
    public void stop() {
        running = false;
        TimerManager.cancelAll();
        thread = null;
    }

    /** Returns true while the loop is actively running. */
    public boolean isRunning() {
        return running;
    }

    /**
     * Returns the most recently measured FPS value.
     * Updated once per second.
     */
    public int getFps() {
        return currentFps;
    }

    // ==========================================
    // CORE LOOP
    // ==========================================

    private void runLoop(Runnable renderRequest) {
        long lastTime = System.nanoTime();
        double delta = 0;

        // FPS tracking init
        frameCount = 0;
        fpsTimer = System.currentTimeMillis();

        while (running) {
            long now = System.nanoTime();
            delta += (now - lastTime) / NS_PER_TICK;
            lastTime = now;

            boolean shouldRender = false;

            // Fixed-timestep updates
            while (delta >= 1.0) {
                float deltaSec = (float) (NS_PER_TICK / 1000000000.0);
                updateCallback.onTick(deltaSec);
                delta -= 1.0;
                shouldRender = true;
            }

            // Request render after catching up on ticks
            if (shouldRender && renderRequest != null) {
                renderRequest.run();
                frameCount++;
            }

            // FPS counter update (once per second)
            long nowMs = System.currentTimeMillis();
            if (nowMs - fpsTimer >= 1000) {
                currentFps = frameCount;
                frameCount = 0;
                fpsTimer = nowMs;
            }

            // Yield CPU to avoid 100% usage
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running = false;
            }
        }
    }
}