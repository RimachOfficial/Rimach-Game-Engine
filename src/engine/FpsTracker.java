package engine;

/**
 * Tracks actual frame completions (real FPS) by counting paintComponent calls.
 * <p>
 * Unlike {@link GameLoop#getFps()} which counts repaint <em>requests</em>,
 * this tracker is called from inside {@code paintComponent()} after the
 * rendering is done, so it reflects what the user actually sees on screen.
 * </p>
 */
public final class FpsTracker {

    private volatile int currentFps = 0;
    private int frameCount = 0;
    private long lastResetTime = System.currentTimeMillis();

    private java.util.function.Consumer<Integer> listener = null;

    public FpsTracker() {}

    /**
     * Registers a callback that receives the measured FPS once per second.
     * Called on the Swing EDT.
     */
    public void setListener(java.util.function.Consumer<Integer> listener) {
        this.listener = listener;
    }

    /**
     * Called at the end of every {@code paintComponent} to record a completed frame.
     * Must be called from the rendering thread (Swing EDT).
     */
    public void recordFrame() {
        frameCount++;
        long now = System.currentTimeMillis();
        if (now - lastResetTime >= 1000) {
            currentFps = frameCount;
            frameCount = 0;
            lastResetTime = now;
            if (listener != null) {
                listener.accept(currentFps);
            }
        }
    }

    /** Returns the most recently measured FPS. */
    public int getFps() {
        return currentFps;
    }

    /** Resets counters (call when stopping the game loop). */
    public void reset() {
        currentFps = 0;
        frameCount = 0;
        lastResetTime = System.currentTimeMillis();
        if (listener != null) {
            listener.accept(0);
        }
    }
}