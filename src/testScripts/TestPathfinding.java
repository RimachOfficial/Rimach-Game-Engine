package testScripts;

import engine.Pathfinding;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for A* pathfinding via {@link Pathfinding}.
 * <p>
 * Creates known walkability grids and verifies that:
 * <ul>
 *   <li>Direct paths return the expected waypoint count</li>
 *   <li>Blocked paths return empty</li>
 *   <li>Start/end on blocked cells return empty</li>
 *   <li>Out-of-bounds coordinates are handled gracefully</li>
 *   <li>Null/empty grid returns empty</li>
 * </ul>
 * </p>
 */
public class TestPathfinding {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all pathfinding test cases.
     */
    public void run() {
        results.add("=== TestPathfinding ===");

        // --- Test 1: Simple straight-line path (all walkable) ---
        boolean[][] openGrid = new boolean[10][10];
        for (int x = 0; x < 10; x++)
            for (int y = 0; y < 10; y++)
                openGrid[x][y] = true;

        List<Pathfinding.Point> path = Pathfinding.findPath(0, 0, 5, 0, openGrid);
        assertNotNull("straight line path not null", path);
        assertTrue("straight line path not empty", !path.isEmpty());
        // Should be 5 steps: (1,0),(2,0),(3,0),(4,0),(5,0)
        assertEqual("straight line path length", 5, path.size());
        if (path.size() >= 5) {
            assertEqual("last waypoint x", 5, path.get(path.size() - 1).x);
            assertEqual("last waypoint y", 0, path.get(path.size() - 1).y);
        }

        // --- Test 2: Blocked target cell ---
        boolean[][] blockedEndGrid = new boolean[10][10];
        for (int x = 0; x < 10; x++)
            for (int y = 0; y < 10; y++)
                blockedEndGrid[x][y] = true;
        blockedEndGrid[3][3] = false; // block the end cell
        path = Pathfinding.findPath(0, 0, 3, 3, blockedEndGrid);
        assertTrue("blocked end returns empty", path.isEmpty());

        // --- Test 3: Blocked start cell ---
        path = Pathfinding.findPath(3, 3, 0, 0, blockedEndGrid);
        assertTrue("blocked start returns empty", path.isEmpty());

        // --- Test 4: Pathfinding around a wall ---
        // Grid: all walkable except a vertical wall at x=2 from y=0..2
        boolean[][] wallGrid = new boolean[10][10];
        for (int x = 0; x < 10; x++)
            for (int y = 0; y < 10; y++)
                wallGrid[x][y] = true;
        wallGrid[2][0] = false;
        wallGrid[2][1] = false;
        wallGrid[2][2] = false;

        // Path from (0,0) to (4,1) must go around the wall
        // Since grid uses 4-directional movement, it must go right->up->up-right or similar
        path = Pathfinding.findPath(0, 0, 4, 1, wallGrid);
        assertNotNull("wall path not null", path);
        assertTrue("wall path not empty", !path.isEmpty());
        // Verify it doesn't pass through the wall at (2,0) or (2,1)
        for (Pathfinding.Point p : path) {
            boolean atWall = (p.x == 2 && p.y >= 0 && p.y <= 2);
            assertFalse("path avoids wall cell", atWall);
        }

        // --- Test 5: Null grid ---
        path = Pathfinding.findPath(0, 0, 5, 5, null);
        assertTrue("null grid returns empty", path.isEmpty());

        // --- Test 6: Empty grid ---
        path = Pathfinding.findPath(0, 0, 0, 0, new boolean[0][0]);
        assertTrue("empty grid returns empty", path.isEmpty());

        // --- Test 7: Out-of-bounds coordinates ---
        boolean[][] smallGrid = new boolean[5][5];
        for (int x = 0; x < 5; x++)
            for (int y = 0; y < 5; y++)
                smallGrid[x][y] = true;
        path = Pathfinding.findPath(-1, 0, 3, 3, smallGrid);
        assertTrue("negative start returns empty", path.isEmpty());

        path = Pathfinding.findPath(0, 0, 10, 10, smallGrid);
        assertTrue("out-of-bounds end returns empty", path.isEmpty());

        // --- Test 8: Same start and end ---
        path = Pathfinding.findPath(4, 4, 4, 4, smallGrid);
        assertNotNull("same start/end not null", path);
        assertTrue("same start/end is empty", path.isEmpty());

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

    private void assertNotNull(String label, Object obj) {
        if (obj != null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected non-null)");
            failed++;
        }
    }
}