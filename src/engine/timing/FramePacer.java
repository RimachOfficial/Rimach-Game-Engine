package engine.timing;

/**
 * Decides how a loop waits between frames.
 * <p>
 * Implementations block the calling thread (they never spin), so a loop that
 * has nothing to do between frames leaves the CPU free. Choose one with
 * {@link FramePacing}.
 * </p>
 */
public interface FramePacer {

    /**
     * Blocks until the next frame should start.
     *
     * @param frameStartNanos    {@link System#nanoTime()} when the current frame began
     * @param tickIntervalNanos  the loop's fixed tick interval in nanoseconds
     */
    void awaitNextFrame(long frameStartNanos, long tickIntervalNanos);
}
