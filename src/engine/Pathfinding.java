package engine;

import engine.math.BoundingBox;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;

/**
 * A grid-based A* pathfinding utility.
 * <p>
 * Callers provide a boolean grid (true = walkable, false = blocked) and
 * start/end coordinates. The result is a list of waypoint grid-cell positions
 * (or world-space positions via the convenience method).
 * </p>
 * 
 * <p>Usage:
 * <pre>{@code
 * boolean[][] grid = new boolean[20][15];
 * // fill grid...
 * List<Pathfinding.Point> path = Pathfinding.findPath(1, 1, 18, 13, grid);
 * for (Pathfinding.Point p : path) {
 *     // move toward each waypoint
 * }
 * }</pre>
 * </p>
 *
 * <h3>Dynamic Obstacles (Callback Overload)</h3>
 * <p>
 * In addition to the fixed boolean grid method, a callback-based overload is
 * available: {@link #findPath(int, int, int, int, WalkableCallback, int, int)}.
 * Instead of passing a pre-built grid, you provide a {@link WalkableCallback} function that
 * is queried on-demand during A* expansion. This allows dynamic obstacles
 * (e.g., moving entities, player position) to be incorporated without rebuilding
 * the entire grid each frame.
 * </p>
 *
 * <p>Example with callback:
 * <pre>{@code
 * Pathfinding.WalkableCallback isWalkable = (x, y) -> {
 *     if (x < 0 || x >= gridW || y < 0 || y >= gridH) return false;
 *     if (!baseGrid[x][y]) return false;
 *     // Exclude cells occupied by dynamic entities
 *     for (Entity e : movingEntities) {
 *         if (e.gridX == x && e.gridY == y) return false;
 *     }
 *     return true;
 * };
 * List<Pathfinding.Point> path = Pathfinding.findPath(1, 1, 18, 13, isWalkable, gridW, gridH);
 * }</pre>
 * </p>
 */
public final class Pathfinding {

    private Pathfinding() {}

    // ==========================================
    // FUNCTIONAL INTERFACE
    // ==========================================

    /**
     * Callback invoked during A* pathfinding to determine whether a grid cell
     * is walkable. Allows dynamic obstacles (moving entities, temporary walls)
     * to be incorporated without rebuilding the whole grid.
     * <p>
     * The callback receives grid-cell coordinates (not pixel coordinates).
     * Implementations should return {@code true} if the cell is traversable.
     * </p>
     */
    @FunctionalInterface
    public interface WalkableCallback {
        /**
         * Returns whether the given grid cell is walkable.
         *
         * @param gridX the x-coordinate (column) in grid-cell space
         * @param gridY the y-coordinate (row) in grid-cell space
         * @return true if the cell is traversable, false otherwise
         */
        boolean isWalkable(int gridX, int gridY);
    }

    // ==========================================
    // INTERNAL HELPER — delegated to AStarSolver
    // ==========================================

    /**
     * Delegates to {@link engine.pathfinding.AStarSolver#search}.
     */
    private static List<Point> astarSearch(int startX, int startY, int endX, int endY,
                                           WalkableCallback isWalkable, int width, int height) {
        return engine.pathfinding.AStarSolver.search(startX, startY, endX, endY, isWalkable, width, height);
    }

    /** Delegates to {@link engine.pathfinding.AStarSolver#heuristic}. */
    private static float heuristic(int x1, int y1, int x2, int y2) {
        return engine.pathfinding.AStarSolver.heuristic(x1, y1, x2, y2);
    }

    // ==========================================
    // GRID-BASED PATHFINDING
    // ==========================================

    /**
     * Finds a path from {@code (startX, startY)} to {@code (endX, endY)}
     * on the given walkability grid using A*.
     * <p>
     * Coordinates are in grid-cell space (not pixel space). To convert
     * world pixel positions to grid cells, divide by cellSize.
     * </p>
     *
     * @param startX grid x of start cell
     * @param startY grid y of start cell
     * @param endX   grid x of end cell
     * @param endY   grid y of end cell
     * @param grid   2D walkability grid where {@code true = walkable}
     * @return ordered list of {@code Point}s from start (exclusive) to end (inclusive),
     *         or empty list if no path exists
     */
    public static List<Point> findPath(int startX, int startY, int endX, int endY, boolean[][] grid) {
        if (grid == null || grid.length == 0 || grid[0].length == 0) {
            return Collections.emptyList();
        }

        int width  = grid.length;      // grid.length is the number of columns (X dimension)
        int height = grid[0].length;   // grid[0].length is the number of rows (Y dimension)

        // Validate bounds
        if (startX < 0 || startX >= width || startY < 0 || startY >= height ||
            endX < 0 || endX >= width || endY < 0 || endY >= height) {
            return Collections.emptyList();
        }

        // If start or end is blocked, no path
        if (!grid[startX][startY] || !grid[endX][endY]) {
            return Collections.emptyList();
        }

        // Wrap grid in a callback and delegate to shared core
        return astarSearch(startX, startY, endX, endY, (x, y) -> grid[x][y], width, height);
    }

    // ==========================================
    // DYNAMIC OBSTACLE GRID BUILDER
    // ==========================================

    /**
     * Creates a grid for pathfinding by cloning the base walkability grid and
     * marking all tiles covered by the given obstacle bounding boxes as blocked.
     * <p>
     * This centralises the obstacle marking logic so callers (e.g. chase,
     * return-to-spawn) can reuse it without duplicating the tile-range loop.
     * </p>
     *
     * @param baseGrid      the original walkability grid (true = walkable, not modified)
     * @param obstacleBoxes list of world-space bounding boxes to mark as blocked
     * @param cellSize      pixel size of each grid cell
     * @return a new boolean grid with obstacles marked as non-walkable (false)
     */
    public static boolean[][] buildGridWithObstacles(boolean[][] baseGrid, List<BoundingBox> obstacleBoxes, int cellSize) {
        if (baseGrid == null || baseGrid.length == 0 || baseGrid[0].length == 0) {
            return baseGrid;
        }
        int gridW = baseGrid.length;
        int gridH = baseGrid[0].length;

        // Clone the base grid
        boolean[][] grid = new boolean[gridW][gridH];
        for (int i = 0; i < gridW; i++) {
            System.arraycopy(baseGrid[i], 0, grid[i], 0, gridH);
        }

        if (obstacleBoxes == null) return grid;

        for (BoundingBox box : obstacleBoxes) {
            BoundingBox.TileRange range = box.toTileRange(cellSize);
            int minGX = Math.max(0, range.minCol);
            int minGY = Math.max(0, range.minRow);
            int maxGX = Math.min(gridW - 1, range.maxCol);
            int maxGY = Math.min(gridH - 1, range.maxRow);
            for (int gx = minGX; gx <= maxGX; gx++) {
                for (int gy = minGY; gy <= maxGY; gy++) {
                    grid[gx][gy] = false;
                }
            }
        }
        return grid;
    }

    // ==========================================
    // ASYNC VARIANT
    // ==========================================

    /**
     * Async variant of {@link #findPath(int, int, int, int, boolean[][])}.
     * Runs the A* search on the common ForkJoinPool, returning a CompletableFuture.
     * <p>
     * Use this to avoid blocking the game thread on expensive pathfinding.
     * Check {@code future.isDone()} in Update() and only grab the result when ready.
     * </p>
     *
     * @param startX grid x of start cell
     * @param startY grid y of start cell
     * @param endX   grid x of end cell
     * @param endY   grid y of end cell
     * @param grid   2D walkability grid where {@code true = walkable}
     * @return a CompletableFuture that completes with the path result
     */
    public static CompletableFuture<List<Point>> findPathAsync(int startX, int startY, int endX, int endY, boolean[][] grid) {
        return CompletableFuture.supplyAsync(() -> findPath(startX, startY, endX, endY, grid),
            ForkJoinPool.commonPool());
    }

    // ==========================================
    // CONVENIENCE METHOD (GameObject → world-space)
    // ==========================================

    /**
     * Convenience method: finds a path between two GameObjects using a grid
     * with the given cell size. Converts world pixel positions to grid cells
     * using Math.floor (handles negative coordinates) and clamps to grid bounds.
     *
     * @param start    the starting GameObject
     * @param end      the target GameObject
     * @param grid     the walkability grid
     * @param cellSize pixel size of each grid cell
     * @return ordered list of world-space waypoints, or empty if no path
     */
    public static List<Point> findPath(GameObject start, GameObject end, boolean[][] grid, int cellSize) {
        if (start == null || end == null) return Collections.emptyList();
        if (grid == null || grid.length == 0 || grid[0].length == 0) return Collections.emptyList();

        int width  = grid.length;
        int height = grid[0].length;

        // Convert pixel positions to tile coords using Math.floor, then clamp
        int startGridX = (int)Math.floor(start.getGameObject_XPos() / (float)cellSize);
        int startGridY = (int)Math.floor(start.getGameObject_YPos() / (float)cellSize);
        int endGridX   = (int)Math.floor(end.getGameObject_XPos() / (float)cellSize);
        int endGridY   = (int)Math.floor(end.getGameObject_YPos() / (float)cellSize);

        startGridX = Math.max(0, Math.min(width  - 1, startGridX));
        startGridY = Math.max(0, Math.min(height - 1, startGridY));
        endGridX   = Math.max(0, Math.min(width  - 1, endGridX));
        endGridY   = Math.max(0, Math.min(height - 1, endGridY));

        List<Point> gridPath = findPath(startGridX, startGridY, endGridX, endGridY, grid);

        // Convert grid cells back to world-space center points
        List<Point> worldPath = new ArrayList<>(gridPath.size());
        for (Point p : gridPath) {
            worldPath.add(new Point(p.x * cellSize + cellSize / 2, p.y * cellSize + cellSize / 2));
        }
        return worldPath;
    }

    // ==========================================
    // CALLBACK-BASED PATHFINDING (dynamic obstacles)
    // ==========================================

    /**
     * Finds a path from {@code (startX, startY)} to {@code (endX, endY)} using
     * a {@link WalkableCallback} instead of a fixed boolean grid.
     * <p>
     * The callback is invoked on-the-fly during A* expansion, allowing dynamic
     * obstacles (moving entities, player position, temporary walls) to be
     * incorporated without rebuilding the entire grid each frame.
     * </p>
     * <p>
     * The {@code gridWidth} and {@code gridHeight} parameters define the bounds
     * of the navigable area. Cells outside these bounds are treated as
     * non-walkable.
     * </p>
     *
     * @param startX    grid x of start cell
     * @param startY    grid y of start cell
     * @param endX      grid x of end cell
     * @param endY      grid y of end cell
     * @param callback  the walkability callback (must handle bounds checks if needed)
     * @param gridWidth  width of the navigable grid (columns)
     * @param gridHeight height of the navigable grid (rows)
     * @return ordered list of {@code Point}s from start (exclusive) to end (inclusive),
     *         or empty list if no path exists
     */
    public static List<Point> findPath(int startX, int startY, int endX, int endY,
                                       WalkableCallback callback, int gridWidth, int gridHeight) {
        if (callback == null || gridWidth <= 0 || gridHeight <= 0) {
            return Collections.emptyList();
        }

        // Validate bounds
        if (startX < 0 || startX >= gridWidth || startY < 0 || startY >= gridHeight ||
            endX < 0 || endX >= gridWidth || endY < 0 || endY >= gridHeight) {
            return Collections.emptyList();
        }

        // If start or end is blocked, no path
        if (!callback.isWalkable(startX, startY) || !callback.isWalkable(endX, endY)) {
            return Collections.emptyList();
        }

        // Delegate to shared A* core
        return astarSearch(startX, startY, endX, endY, callback, gridWidth, gridHeight);
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /**
     * A simple 2D integer point for path waypoints.
     */
    public static final class Point {
        public final int x;
        public final int y;

        public Point(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Point)) return false;
            Point p = (Point) o;
            return x == p.x && y == p.y;
        }

        @Override
        public int hashCode() {
            return 31 * x + y;
        }

        @Override
        public String toString() {
            return "(" + x + ", " + y + ")";
        }
    }

}