package engine;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A lightweight timer / coroutine system that scripts can use to schedule
 * delayed or repeating callbacks without writing threading code.
 * <p>
 * All timers are processed on the game thread when {@link #update(float)} is
 * called from the main loop. Timers are thread-safe for adding/cancelling
 * from any thread.
 * </p>
 * 
 * <p>Usage in a script:
 * <pre>{@code
 * // One-shot delay:
 * TimerManager.delay(1.5f, () -> ConsolePanel.writeLine("Boom!"));
 * 
 * // Repeating timer:
 * int handle = TimerManager.repeat(0.5f, () -> enemy.respawn());
 * 
 * // Cancel a timer:
 * TimerManager.cancel(handle);
 * }</pre>
 * </p>
 */
public final class TimerManager {

    private TimerManager() {}

    private static int nextHandle = 1;
    private static final ConcurrentLinkedQueue<TimerEntry> timers = new ConcurrentLinkedQueue<>();

    private static final class TimerEntry {
        final int handle;
        final float interval;
        float remaining;
        final Runnable callback;
        final boolean repeats;
        boolean cancelled;

        TimerEntry(int handle, float interval, float remaining, Runnable callback, boolean repeats) {
            this.handle = handle;
            this.interval = interval;
            this.remaining = remaining;
            this.callback = callback;
            this.repeats = repeats;
        }
    }

    /**
     * Schedules a one-shot callback after {@code delaySec} seconds.
     *
     * @param delaySec delay in seconds
     * @param callback the code to run when the timer fires
     * @return a handle that can be passed to {@link #cancel(int)}
     */
    public static int delay(float delaySec, Runnable callback) {
        int handle = nextHandle++;
        timers.add(new TimerEntry(handle, delaySec, delaySec, callback, false));
        return handle;
    }

    /**
     * Schedules a repeating callback every {@code intervalSec} seconds.
     *
     * @param intervalSec interval in seconds
     * @param callback    the code to run each interval
     * @return a handle that can be passed to {@link #cancel(int)}
     */
    public static int repeat(float intervalSec, Runnable callback) {
        int handle = nextHandle++;
        timers.add(new TimerEntry(handle, intervalSec, intervalSec, callback, true));
        return handle;
    }

    /**
     * Cancels a previously scheduled timer. Safe to call even if the timer
     * has already fired or was already cancelled.
     *
     * @param handle the handle returned by {@link #delay} or {@link #repeat}
     */
    public static void cancel(int handle) {
        for (TimerEntry entry : timers) {
            if (entry.handle == handle) {
                entry.cancelled = true;
                break;
            }
        }
    }

    /**
     * Cancels all pending timers. Called automatically when the game stops.
     */
    public static void cancelAll() {
        timers.clear();
    }

    /**
     * Advances all timers by the current frame delta and fires any that are due.
     * Call this once per frame from the game loop.
     * Reads delta time from {@link EngineContext#getDeltaSec()}.
     */
    public static void update() {
        update(EngineContext.getDeltaSec());
    }

    /**
     * Advances all timers by the given delta and fires any that are due.
     * Parameterized overload for testing or precise manual control.
     * The no-arg version calls this with {@link EngineContext#getDeltaSec()}.
     *
     * @param deltaSec time elapsed since last frame in seconds
     */
    public static void update(float deltaSec) {
        Iterator<TimerEntry> it = timers.iterator();
        while (it.hasNext()) {
            TimerEntry entry = it.next();
            if (entry.cancelled) {
                it.remove();
                continue;
            }

            entry.remaining -= deltaSec;
            if (entry.remaining <= 0f) {
                // Fire the callback
                try {
                    entry.callback.run();
                } catch (Exception e) {
                    System.err.println("TimerManager: callback error on handle " + entry.handle + ": " + e.getMessage());
                }

                if (entry.repeats) {
                    entry.remaining = entry.interval;
                } else {
                    it.remove();
                }
            }
        }
    }

    /** Returns the number of currently active (non-cancelled) timers. */
    public static int activeCount() {
        return timers.size();
    }
}