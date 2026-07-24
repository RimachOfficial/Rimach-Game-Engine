package testScripts;

import engine.TimerManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Automated test for {@link TimerManager} delay/repeat/cancel functionality.
 * <p>
 * Verifies that:
 * <ul>
 *   <li>delay() fires after the correct number of update() calls</li>
 *   <li>repeat() fires multiple times</li>
 *   <li>cancel() prevents a pending timer from firing</li>
 *   <li>cancelAll() clears all timers</li>
 *   <li>activeCount() returns correct values</li>
 * </ul>
 * </p>
 */
public class TestTimers {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all timer test cases.
     */
    public void run() {
        results.add("=== TestTimers ===");

        // Reset any leftover state
        TimerManager.cancelAll();

        // --- Test 1: delay() fires once ---
        AtomicBoolean fired = new AtomicBoolean(false);
        int handle = TimerManager.delay(0.1f, () -> fired.set(true));
        assertTrue("delay handle > 0", handle > 0);

        // Simulate 3 updates of 0.05s each = 0.15s total, should fire after 2nd update
        TimerManager.update(0.05f); // t=0.05, remaining=0.05
        assertFalse("delay not fired at 0.05s", fired.get());
        TimerManager.update(0.05f); // t=0.10, remaining=0.00 → fires
        assertTrue("delay fired at 0.10s", fired.get());

        // --- Test 2: repeat() fires multiple times ---
        TimerManager.cancelAll();
        AtomicInteger count = new AtomicInteger(0);
        TimerManager.repeat(0.1f, () -> count.incrementAndGet());

        TimerManager.update(0.1f);  // t=0.1 → fire 1
        assertEqual("repeat fired once", 1, count.get());
        TimerManager.update(0.1f);  // t=0.2 → fire 2
        assertEqual("repeat fired twice", 2, count.get());
        TimerManager.update(0.1f);  // t=0.3 → fire 3
        assertEqual("repeat fired thrice", 3, count.get());

        // --- Test 3: cancel() prevents a pending timer ---
        TimerManager.cancelAll();
        AtomicBoolean cancelledTimerFired = new AtomicBoolean(false);
        int cancelHandle = TimerManager.delay(0.1f, () -> cancelledTimerFired.set(true));
        TimerManager.cancel(cancelHandle);
        TimerManager.update(0.2f); // plenty of time to fire
        assertFalse("cancelled timer did not fire", cancelledTimerFired.get());

        // --- Test 4: cancelAll() clears all timers ---
        TimerManager.cancelAll();
        AtomicBoolean timer1 = new AtomicBoolean(false);
        AtomicBoolean timer2 = new AtomicBoolean(false);
        TimerManager.delay(0.1f, () -> timer1.set(true));
        TimerManager.delay(0.1f, () -> timer2.set(true));
        TimerManager.cancelAll();
        TimerManager.update(0.2f);
        assertFalse("timer1 not fired after cancelAll", timer1.get());
        assertFalse("timer2 not fired after cancelAll", timer2.get());

        // --- Test 5: activeCount() ---
        TimerManager.cancelAll();
        assertEqual("activeCount is 0 after cancelAll", 0, TimerManager.activeCount());

        TimerManager.delay(1.0f, () -> {});
        assertEqual("activeCount is 1 after delay", 1, TimerManager.activeCount());

        TimerManager.delay(1.0f, () -> {});
        assertEqual("activeCount is 2 after second delay", 2, TimerManager.activeCount());

        TimerManager.cancelAll();
        assertEqual("activeCount is 0 after second cancelAll", 0, TimerManager.activeCount());

        // --- Test 6: Nested callbacks work (timer fires another timer) ---
        TimerManager.cancelAll();
        AtomicBoolean innerFired = new AtomicBoolean(false);
        TimerManager.delay(0.1f, () -> {
            TimerManager.delay(0.1f, () -> innerFired.set(true));
        });
        TimerManager.update(0.1f); // outer fires, creates inner
        TimerManager.update(0.1f); // inner fires
        assertTrue("nested timer chain works", innerFired.get());

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    /**
     * Returns the collected test result messages.
     */
    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected true)");
            failed++;
        }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected false)");
            failed++;
        }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }
}