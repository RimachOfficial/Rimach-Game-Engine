package engine.timing;

import java.awt.DisplayMode;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Paces frames to the display's refresh rate instead of the tick rate, and
 * syncs with the display after each frame.
 * <p>
 * Swing has no call that blocks until the display's vertical blank, so this
 * pacer parks (never spins) until the next refresh interval and then calls
 * {@link Toolkit#sync()}, which pushes the frame to the display. Game ticks
 * still run at the fixed tick rate; only the frame rate follows the display.
 * A port to a platform with a real vertical-blank callback (for example
 * Android's Choreographer) can provide its own {@link FramePacer}.
 * </p>
 */
public final class VSyncPacer implements FramePacer {

    /** Refresh rate used when the display doesn't report one. */
    public static final int FALLBACK_REFRESH_RATE = 60;

    private final int refreshRate;
    private final long refreshIntervalNanos;
    private final LongSupplier clock;
    private final LongConsumer parker;
    private final Runnable displaySync;

    /** Uses the default screen's refresh rate (or {@value #FALLBACK_REFRESH_RATE} Hz). */
    public VSyncPacer() {
        this(detectRefreshRate(), System::nanoTime, LockSupport::parkNanos, VSyncPacer::syncDisplay);
    }

    /**
     * @param refreshRate the display refresh rate in Hz
     * @param clock       returns the current time in nanoseconds
     * @param parker      blocks the thread for about the given nanoseconds
     * @param displaySync pushes the finished frame to the display
     */
    public VSyncPacer(int refreshRate, LongSupplier clock, LongConsumer parker, Runnable displaySync) {
        this.refreshRate = refreshRate > 0 ? refreshRate : FALLBACK_REFRESH_RATE;
        this.refreshIntervalNanos = 1_000_000_000L / this.refreshRate;
        this.clock = clock;
        this.parker = parker;
        this.displaySync = displaySync;
    }

    /** The refresh rate frames are paced to, in Hz. */
    public int getRefreshRate() {
        return refreshRate;
    }

    @Override
    public void awaitNextFrame(long frameStartNanos, long tickIntervalNanos) {
        displaySync.run();
        ParkNanosPacer.parkUntil(frameStartNanos + refreshIntervalNanos, clock, parker);
    }

    /** The default screen's refresh rate, or {@link #FALLBACK_REFRESH_RATE} when unknown. */
    public static int detectRefreshRate() {
        try {
            if (GraphicsEnvironment.isHeadless()) return FALLBACK_REFRESH_RATE;
            DisplayMode mode = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDisplayMode();
            int rate = mode.getRefreshRate();
            return rate == DisplayMode.REFRESH_RATE_UNKNOWN || rate <= 0 ? FALLBACK_REFRESH_RATE : rate;
        } catch (RuntimeException | Error e) {
            return FALLBACK_REFRESH_RATE;
        }
    }

    private static void syncDisplay() {
        if (!GraphicsEnvironment.isHeadless()) {
            Toolkit.getDefaultToolkit().sync();
        }
    }
}
