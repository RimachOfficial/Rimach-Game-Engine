package engine;

/**
 * A reusable fixed-timestep game loop that owns timing, FPS tracking,
 * and thread lifecycle.
 * <p>
 * Separates the "how to run a game loop" from the "what to update each frame",
 * eliminating the duplicated loop logic shared by
 * {@code GamePanel} and {@code StandalonePlayer}.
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
    private volatile boolean paused = false;
    private Thread thread;

    // FPS tracking
    private volatile int currentFps = 0;
    private int frameCount = 0;
    private long fpsTimer = 0;

    // ==========================================
    // PROFILING STATE
    // ==========================================

    /** Whether profiling is enabled. Default true. */
    private volatile boolean profilingEnabled = true;

    /** Number of recent tick durations to keep for rolling average. */
    private static final int PROFILE_WINDOW = 60;

    /** Circular buffer of recent tick durations in nanoseconds. */
    private final long[] tickTimesNanos = new long[PROFILE_WINDOW];

    /** Current index in the circular buffer. */
    private int profileIndex = 0;

    /** Number of ticks recorded so far (capped at PROFILE_WINDOW). */
    private int profileCount = 0;

    /** The minimum tick duration in the current window (nanos). */
    private volatile long minTickTime = 0;

    /** The maximum tick duration in the current window (nanos). */
    private volatile long maxTickTime = 0;

    /** Threshold in nanoseconds above which a slow-tick warning is logged (default ≈16.67ms = 60 FPS budget). */
    private volatile long slowTickThreshold = (long) NS_PER_TICK;

    /** Whether to log slow ticks to stderr. Default true. */
    private volatile boolean warnOnSlowTick = true;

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
    /**
     * Pauses or resumes the game. While paused no ticks run (scripts, timers and
     * physics are frozen) but frames keep rendering. Resuming continues from the
     * same state without replaying the paused time.
     *
     * @param paused true to pause, false to resume
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /** True while the game is paused. */
    public boolean isPaused() {
        return paused;
    }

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

        // Profiling reset
        profileIndex = 0;
        profileCount = 0;

        while (running) {
            long now = System.nanoTime();
            delta += (now - lastTime) / NS_PER_TICK;
            lastTime = now;

            boolean shouldRender = false;

            if (paused) {
                // Frozen: drop the elapsed time so resuming doesn't replay it,
                // but keep drawing frames at the tick rate (HUDs, overlays).
                // Only whole ticks are dropped; the fraction carries over, as it does
                // while playing, so frames keep coming every tick.
                if (delta >= 1.0) {
                    delta -= Math.floor(delta);
                    shouldRender = true;
                }
            }

            // Fixed-timestep updates
            while (!paused && delta >= 1.0) {
                long tickStartNanos = profilingEnabled ? System.nanoTime() : 0;

                float deltaSec = (float) (NS_PER_TICK / 1000000000.0);
                // Each tick holds the scene lock so rendering never sees it half-updated
                java.util.concurrent.locks.ReentrantLock sceneLock = EngineContext.getSceneLock();
                sceneLock.lock();
                try {
                    updateCallback.onTick(deltaSec);
                } finally {
                    sceneLock.unlock();
                }
                delta -= 1.0;
                shouldRender = true;

                // Profile this tick's duration
                if (profilingEnabled) {
                    long tickDuration = System.nanoTime() - tickStartNanos;
                    recordTickTime(tickDuration);

                    // Warn if this tick exceeded the threshold
                    if (warnOnSlowTick && tickDuration > slowTickThreshold) {
                        System.err.println("[PROFILE] Slow tick: " + (tickDuration / 1_000_000) + " ms"
                            + " (threshold: " + (slowTickThreshold / 1_000_000) + " ms)");
                    }
                }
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

            // --- Frame-pacing: cooperative yield + minimal spin ---
            long elapsedNanos = System.nanoTime() - lastTime;
            long remainingNanos = (long) NS_PER_TICK - elapsedNanos;

            if (remainingNanos > 1_000_000) {
                // Sleep for most of the remaining time
                long sleepNs = remainingNanos - 200_000; // leave 200μs for yield+spin
                long sleepMs = sleepNs / 1_000_000;
                int sleepNsRem = (int) (sleepNs % 1_000_000);
                if (sleepMs > 0 || sleepNsRem > 0) {
                    try {
                        // Use nanosecond-precision sleep where available
                        Thread.sleep(Math.max(1, sleepMs), Math.max(0, sleepNsRem - 100_000));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        running = false;
                    }
                }
                // Cooperative yield for ~100μs
                long yieldDeadline = System.nanoTime() + 100_000;
                while (System.nanoTime() < yieldDeadline) {
                    Thread.onSpinWait(); // hint to OS scheduler (JEP 285)
                }
                // Minimal spin for the final ~100μs for precision
                long spinTarget = lastTime + (long) NS_PER_TICK - 100_000;
                while (System.nanoTime() < spinTarget) {
                    Thread.onSpinWait(); // still cooperative, but tighter
                }
            }
            // If remainingNanos <= 1ms, we're already out of budget — skip pacing
        }
    }

    // ==========================================
    // PROFILING PUBLIC API
    // ==========================================

    /**
     * Records a tick duration into the rolling circular buffer and
     * updates the min/max values for the current window.
     *
     * @param tickDurationNanos the time the tick took to execute, in nanoseconds
     */
    private void recordTickTime(long tickDurationNanos) {
        tickTimesNanos[profileIndex] = tickDurationNanos;
        profileIndex = (profileIndex + 1) % PROFILE_WINDOW;
        if (profileCount < PROFILE_WINDOW) {
            profileCount++;
        }

        // Recalculate min/max over the window
        int count = Math.min(profileCount, PROFILE_WINDOW);
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (int i = 0; i < count; i++) {
            long t = tickTimesNanos[i];
            if (t < min) min = t;
            if (t > max) max = t;
        }
        this.minTickTime = min;
        this.maxTickTime = max;
    }

    /**
     * Returns the minimum tick time (in milliseconds) over the last ~60 frames.
     *
     * @return minimum tick duration in ms
     */
    public double getMinTickMs() {
        return minTickTime / 1_000_000.0;
    }

    /**
     * Returns the maximum tick time (in milliseconds) over the last ~60 frames.
     *
     * @return maximum tick duration in ms
     */
    public double getMaxTickMs() {
        return maxTickTime / 1_000_000.0;
    }

    /**
     * Returns the average tick time (in milliseconds) over the last ~60 frames.
     *
     * @return average tick duration in ms, or 0 if no ticks recorded
     */
    public double getAvgTickMs() {
        int count = Math.min(profileCount, PROFILE_WINDOW);
        if (count == 0) return 0.0;
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += tickTimesNanos[i];
        }
        return (sum / (double) count) / 1_000_000.0;
    }

    /**
     * Returns the profiling endabled flag.
     */
    public boolean isProfilingEnabled() {
        return profilingEnabled;
    }

    /**
     * Enables or disables tick profiling. When disabled, no timing data
     * is collected and slow-tick warnings are suppressed.
     */
    public void setProfilingEnabled(boolean enabled) {
        this.profilingEnabled = enabled;
    }

    /**
     * Returns the current slow-tick warning threshold in milliseconds.
     */
    public long getSlowTickThresholdMs() {
        return slowTickThreshold / 1_000_000;
    }

    /**
     * Sets the threshold above which a tick duration triggers a warning.
     *
     * @param thresholdMs threshold in milliseconds (e.g. 16 for 16ms = ~60 FPS)
     */
    public void setSlowTickThresholdMs(long thresholdMs) {
        this.slowTickThreshold = thresholdMs * 1_000_000;
    }

    /**
     * Returns whether slow-tick warnings are printed to stderr.
     */
    public boolean isWarnOnSlowTick() {
        return warnOnSlowTick;
    }

    /**
     * Enables or disables slow-tick warning messages.
     */
    public void setWarnOnSlowTick(boolean warn) {
        this.warnOnSlowTick = warn;
    }
}