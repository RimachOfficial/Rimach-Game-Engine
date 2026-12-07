package testScripts;

import userScripts.CoinCollector;
import userScripts.SampleScript;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for the starter scripts in {@code src/userScripts/}.
 * <p>
 * Games keep their own scripts (and their tests) with the game; the engine
 * only ships these starters.
 * </p>
 */
public class TestUserScripts {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all userScript test cases and collects results.
     */
    public void run() {
        results.add("=== TestUserScripts ===");
        testCoinCollector_Defaults();
        testSampleScript_Defaults();
        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    /**
     * Returns the collected test result messages.
     */
    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // CoinCollector Tests
    // ==========================================

    private void testCoinCollector_Defaults() {
        CoinCollector cc = new CoinCollector();
        assertEqual("CoinCollector: default speed", 5, cc.speed);
        assertEqual("CoinCollector: default score", 0, cc.score);
        assertEqual("CoinCollector: default collectedMessage", "Coin Collected!", cc.collectedMessage);
        assertEqual("CoinCollector: default screenShakeIntencity", 0f, cc.screenShakeIntencity);
        assertEqual("CoinCollector: default screenShakeDuration", 0f, cc.screenShakeDuration);
    }

    // ==========================================
    // SampleScript Tests
    // ==========================================

    private void testSampleScript_Defaults() {
        SampleScript ss = new SampleScript();
        assertEqual("SampleScript: default message", "Hello World", ss.message);
        assertEqual("SampleScript: default speed", 10, ss.speed);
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

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected.equals(actual)) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")");
            failed++;
        }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected non-null)");
            failed++;
        }
    }

    private void assertNull(String label, Object obj) {
        if (obj == null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected null, got \"" + obj + "\")");
            failed++;
        }
    }
}