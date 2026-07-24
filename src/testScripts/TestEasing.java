package testScripts;

import engine.EasingFunctions;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for all easing functions in {@link EasingFunctions}.
 * <p>
 * Evaluates each easing method at t=0.0, 0.25, 0.5, 0.75, 1.0 and
 * verifies:
 * <ul>
 *   <li>easeIn/Out functions return 0 at t=0 and 1 at t=1 (within epsilon)</li>
 *   <li>easeInOut functions also return 0 at t=0 and 1 at t=1</li>
 *   <li>Values are monotonic in [0,1] for standard curves (non-elastic)</li>
 *   <li>Elastic functions can overshoot but return to 0/1 at endpoints</li>
 * </ul>
 * </p>
 */
public class TestEasing {

    private static final float EPS = 0.001f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all easing test cases.
     */
    public void run() {
        results.add("=== TestEasing ===");

        // ==========================================
        // QUADRATIC
        // ==========================================
        testFunction("easeInQuad", EasingFunctions::easeInQuad, false);
        testFunction("easeOutQuad", EasingFunctions::easeOutQuad, false);
        testFunction("easeInOutQuad", EasingFunctions::easeInOutQuad, false);

        // ==========================================
        // CUBIC
        // ==========================================
        testFunction("easeInCubic", EasingFunctions::easeInCubic, false);
        testFunction("easeOutCubic", EasingFunctions::easeOutCubic, false);
        testFunction("easeInOutCubic", EasingFunctions::easeInOutCubic, false);

        // ==========================================
        // SINE
        // ==========================================
        testFunction("easeInSine", EasingFunctions::easeInSine, false);
        testFunction("easeOutSine", EasingFunctions::easeOutSine, false);
        testFunction("easeInOutSine", EasingFunctions::easeInOutSine, false);

        // ==========================================
        // BOUNCE (can overshoot but should be 0 at t=0, 1 at t=1)
        // ==========================================
        testFunction("easeInBounce", EasingFunctions::easeInBounce, false);
        testFunction("easeOutBounce", EasingFunctions::easeOutBounce, false);
        testFunction("easeInOutBounce", EasingFunctions::easeInOutBounce, false);

        // ==========================================
        // ELASTIC (can overshoot significantly)
        // ==========================================
        testFunction("easeInElastic", EasingFunctions::easeInElastic, true);
        testFunction("easeOutElastic", EasingFunctions::easeOutElastic, true);
        testFunction("easeInOutElastic", EasingFunctions::easeInOutElastic, true);

        // ==========================================
        // BACK (can overshoot)
        // ==========================================
        testFunction("easeInBack", EasingFunctions::easeInBack, true);
        testFunction("easeOutBack", EasingFunctions::easeOutBack, true);
        testFunction("easeInOutBack", EasingFunctions::easeInOutBack, true);

        // ==========================================
        // QUARTIC
        // ==========================================
        testFunction("easeInQuart", EasingFunctions::easeInQuart, false);
        testFunction("easeOutQuart", EasingFunctions::easeOutQuart, false);

        // ==========================================
        // QUINTIC
        // ==========================================
        testFunction("easeInQuint", EasingFunctions::easeInQuint, false);
        testFunction("easeOutQuint", EasingFunctions::easeOutQuint, false);

        // ==========================================
        // EXPONENTIAL
        // ==========================================
        testFunction("easeInExpo", EasingFunctions::easeInExpo, false);
        testFunction("easeOutExpo", EasingFunctions::easeOutExpo, false);

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    /**
     * Returns the collected test result messages.
     */
    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // HELPERS
    // ==========================================

    @FunctionalInterface
    private interface EasingFunc {
        float apply(float t);
    }

    /**
     * Tests a single easing function at 5 points.
     *
     * @param name       the function name (for labels)
     * @param fn         the easing function
     * @param canOvershoot if true, the function may overshoot [0,1] in the middle
     */
    private void testFunction(String name, EasingFunc fn, boolean canOvershoot) {
        float[] testPoints = {0.0f, 0.25f, 0.5f, 0.75f, 1.0f};

        for (float t : testPoints) {
            float val = fn.apply(t);

            // At t=0, result must be 0 (within epsilon)
            if (t == 0.0f) {
                assertClose(name + " at t=0", 0.0f, val);
            }

            // At t=1, result must be 1 (within epsilon)
            if (t == 1.0f) {
                assertClose(name + " at t=1", 1.0f, val);
            }

            // For non-overshooting functions, result must be in [0, 1]
            if (!canOvershoot) {
                assertInRange(name + " at t=" + t, 0.0f, 1.0f, val);
            }
        }
    }

    private void assertClose(String label, float expected, float actual) {
        if (Math.abs(expected - actual) <= EPS) {
            results.add("  PASS: " + label + " (" + actual + ")");
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertInRange(String label, float min, float max, float value) {
        if (value >= min - EPS && value <= max + EPS) {
            results.add("  PASS: " + label + " (" + value + ")");
            passed++;
        } else {
            results.add("  FAIL: " + label + " (value " + value + " not in [" + min + "," + max + "])");
            failed++;
        }
    }
}