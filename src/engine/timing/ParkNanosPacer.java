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
 */
public final class ParkNanosPacer implements FramePacer {

    private final LongSupplier clock;
    private final LongConsumer parker;

    /** Uses {@link System#nanoTime()} and {@link LockSupport#parkNanos(long)}. */
    public ParkNanosPacer() {
        this(System::nanoTime, LockSupport::parkNanos);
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
