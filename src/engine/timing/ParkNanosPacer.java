package engine.timing;

import java.util.concurrent.locks.LockSupport;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Paces frames at the loop's tick rate by parking the thread with
 * {@link LockSupport#parkNanos(long)} until the frame's time is up.
 * <p>
 * The thread sleeps for the whole remaining time. If the OS wakes it early it
 * parks again for what is left, so it never spins. A frame that ran late
 * doesn't wait at all.
 * </p>
 * <p>
 * Windows wakes parked threads only about every 15.6 ms by default, which would
 * halve a 60 FPS loop. The first pacer on Windows therefore keeps the system timer
 * at 1 ms: the JVM does that for as long as any thread is in a {@code Thread.sleep}
 * that isn't a multiple of 10 ms, so one daemon thread sleeps for good.
 * </p>
 */
public final class ParkNanosPacer implements FramePacer {

    private final LongSupplier clock;
    private final LongConsumer parker;

    /** Uses {@link System#nanoTime()} and {@link LockSupport#parkNanos(long)}. */
    public ParkNanosPacer() {
        this(System::nanoTime, LockSupport::parkNanos);
        WindowsTimer.keepPrecise();
    }

    private static final class WindowsTimer {
        static {
            if (System.getProperty("os.name", "").startsWith("Windows")) {
                Thread t = new Thread(() -> {
                    try {
                        Thread.sleep(Long.MAX_VALUE);
                    } catch (InterruptedException ignored) {
                        // nothing left to keep awake
                    }
                }, "PreciseTimer");
                t.setDaemon(true);
                t.start();
            }
        }

        /** Loads this class, which starts the thread once. */
        static void keepPrecise() {}
    }

    /**
     * @param clock  returns the current time in nanoseconds
     * @param parker blocks the thread for about the given nanoseconds
     */
    public ParkNanosPacer(LongSupplier clock, LongConsumer parker) {
        this.clock = clock;
        this.parker = parker;
    }

    @Override
    public void awaitNextFrame(long frameStartNanos, long tickIntervalNanos) {
        parkUntil(frameStartNanos + tickIntervalNanos, clock, parker);
    }

    /**
     * Parks until {@code deadlineNanos}, parking again after early wake-ups.
     * Returns early if the thread is interrupted.
     */
    static void parkUntil(long deadlineNanos, LongSupplier clock, LongConsumer parker) {
        long remaining = deadlineNanos - clock.getAsLong();
        while (remaining > 0 && !Thread.currentThread().isInterrupted()) {
            parker.accept(remaining);
            remaining = deadlineNanos - clock.getAsLong();
        }
    }
}
