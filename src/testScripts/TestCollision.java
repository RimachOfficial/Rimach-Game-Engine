package testScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.math.BoundingBox;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for collision detection via {@link UIColliderComponent}.
 * <p>
 * Creates two GameObjects with colliders at known positions and verifies
 * that {@code isOverlapping()} returns correct results for overlapping,
 * non-overlapping, and edge-touching configurations.
 * </p>
 *
 * <p>Usage from TestRunner:
 * <pre>{@code
 * TestCollision test = new TestCollision();
 * test.run();
 * List<String> results = test.getResults();
 * }</pre>
 * </p>
 */
public class TestCollision {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all collision test cases and collects results.
     */
    public void run() {
        results.add("=== TestCollision ===");

        // Create test GameObjects (not added to any scene)
        GameObject objA = new GameObject(100, 100, "TestA");
        GameObject objB = new GameObject(200, 100, "TestB");

        UIColliderComponent colliderA = new UIColliderComponent();
        colliderA.width = 50;
        colliderA.height = 50;
        colliderA.showDebug = false;
        objA.Add_Script(colliderA);

        UIColliderComponent colliderB = new UIColliderComponent();
        colliderB.width = 50;
        colliderB.height = 50;
        colliderB.showDebug = false;
        objB.Add_Script(colliderB);

        // --- Test 1: Non-overlapping objects ---
        // A at (100,100) size 50x50 → box [100..150, 100..150]
        // B at (200,100) size 50x50 → box [200..250, 100..150]
        // Gap of 50px → no overlap
        assertFalse("non-overlapping objects", colliderA.getBoundingBox(objA).overlaps(colliderB.getBoundingBox(objB)));

        // --- Test 2: Overlapping objects ---
        objB.setGameObject_XPos(120);
        // B at (120,100) size 50x50 → box [120..170, 100..150]
        // A box [100..150, 100..150] → overlaps in [120..150, 100..150]
        assertTrue("overlapping objects", colliderA.getBoundingBox(objA).overlaps(colliderB.getBoundingBox(objB)));

        // --- Test 3: Edge-touching (should NOT count as overlap with strict BoundingBox) ---
        objB.setGameObject_XPos(150);
        // B at (150,100) size 50x50 → box [150..200, 100..150]
        // A box [100..150, 100..150] → touching at x=150 edge
        // BoundingBox.overlaps() uses strict comparisons, so touching edges = no overlap
        assertFalse("edge-touching objects (strict bounds)", colliderA.getBoundingBox(objA).overlaps(colliderB.getBoundingBox(objB)));

        // --- Test 4: Null other object ---
        assertFalse("null other object", colliderA.getBoundingBox(objA).overlaps(null));

        // --- Test 5: getBoundingBox correctness ---
        objA.setGameObject_XPos(300);
        objA.setGameObject_YPos(400);
        colliderA.offsetX = 10;
        colliderA.offsetY = 20;
        BoundingBox box = colliderA.getBoundingBox(objA);
        // Expected: x=300+10=310, y=400+20=420, width=50, height=50
        assertEqual("bounding box x", 310f, box.x);
        assertEqual("bounding box y", 420f, box.y);
        assertEqual("bounding box width", 50f, box.width);
        assertEqual("bounding box height", 50f, box.height);

        // --- Test 6: containsPoint ---
        assertTrue("contains point inside", colliderA.getBoundingBox(objA).containsPoint(320, 430));
        assertFalse("contains point outside", colliderA.getBoundingBox(objA).containsPoint(100, 100));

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

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }
}