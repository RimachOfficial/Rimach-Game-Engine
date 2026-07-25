package engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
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
 */
public final class Pathfinding {

    private Pathfinding() {}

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

        int rows = grid.length;
        int cols = grid[0].length;

        // Validate bounds
        if (startX < 0 || startX >= rows || startY < 0 || startY >= cols ||
            endX < 0 || endX >= rows || endY < 0 || endY >= cols) {
            return Collections.emptyList();
        }

        // If start or end is blocked, no path
        if (!grid[startX][startY] || !grid[endX][endY]) {
            return Collections.emptyList();
        }

        // A* open set
        PriorityQueue<Node> openSet = new PriorityQueue<>();
        boolean[][] closedSet = new boolean[rows][cols];
        Node[][] cameFrom = new Node[rows][cols];
        float[][] gScore = new float[rows][cols];

        for (int x = 0; x < rows; x++) {
            for (int y = 0; y < cols; y++) {
                gScore[x][y] = Float.MAX_VALUE;
            }
        }

        gScore[startX][startY] = 0;
        openSet.add(new Node(startX, startY, heuristic(startX, startY, endX, endY)));

        // 4-directional movement (change to 8 for diagonals)
        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};

        while (!openSet.isEmpty()) {
            Node current = openSet.poll();

            if (current.x == endX && current.y == endY) {
                return reconstructPath(cameFrom, current);
            }

            closedSet[current.x][current.y] = true;

            for (int i = 0; i < 4; i++) {
                int nx = current.x + dx[i];
                int ny = current.y + dy[i];

                if (nx < 0 || nx >= rows || ny < 0 || ny >= cols) continue;
                if (closedSet[nx][ny]) continue;
                if (!grid[nx][ny]) continue;

                float tentativeG = gScore[current.x][current.y] + 1f;
                if (tentativeG < gScore[nx][ny]) {
                    cameFrom[nx][ny] = current;
                    gScore[nx][ny] = tentativeG;
                    float f = tentativeG + heuristic(nx, ny, endX, endY);

                    Node neighbor = new Node(nx, ny, f);
                    if (!openSet.contains(neighbor)) {
                        openSet.add(neighbor);
                    }
                }
            }
        }

        return Collections.emptyList(); // no path found
    }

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
            int minGX = Math.max(0, (int)(box.x / cellSize));
            int minGY = Math.max(0, (int)(box.y / cellSize));
            int maxGX = Math.min(gridW - 1, (int)((box.x + box.width - 1) / cellSize));
            int maxGY = Math.min(gridH - 1, (int)((box.y + box.height - 1) / cellSize));
            for (int gx = minGX; gx <= maxGX; gx++) {
                for (int gy = minGY; gy <= maxGY; gy++) {
                    grid[gx][gy] = false;
                }
            }
        }
        return grid;
    }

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

    /**
     * Convenience method: finds a path between two GameObjects using a grid
     * with the given cell size. Converts world pixel positions to grid cells.
     *
     * @param start    the starting GameObject
     * @param end      the target GameObject
     * @param grid     the walkability grid
     * @param cellSize pixel size of each grid cell
     * @return ordered list of world-space waypoints, or empty if no path
     */
    public static List<Point> findPath(GameObject start, GameObject end, boolean[][] grid, int cellSize) {
        if (start == null || end == null) return Collections.emptyList();

        int startGridX = start.getGameObject_XPos() / cellSize;
        int startGridY = start.getGameObject_YPos() / cellSize;
        int endGridX = end.getGameObject_XPos() / cellSize;
        int endGridY = end.getGameObject_YPos() / cellSize;

        List<Point> gridPath = findPath(startGridX, startGridY, endGridX, endGridY, grid);

        // Convert grid cells back to world-space center points
        List<Point> worldPath = new ArrayList<>(gridPath.size());
        for (Point p : gridPath) {
            worldPath.add(new Point(p.x * cellSize + cellSize / 2, p.y * cellSize + cellSize / 2));
        }
        return worldPath;
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private static float heuristic(int x1, int y1, int x2, int y2) {
        // Manhattan distance
        return Math.abs(x1 - x2) + Math.abs(y1 - y2);
    }

    private static List<Point> reconstructPath(Node[][] cameFrom, Node current) {
        List<Point> path = new ArrayList<>();
        while (cameFrom[current.x][current.y] != null) {
            path.add(new Point(current.x, current.y));
            current = cameFrom[current.x][current.y];
        }
        Collections.reverse(path);
        return path;
    }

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

    /**
     * Internal A* node with fScore stored inline for PriorityQueue ordering.
     */
    private static final class Node implements Comparable<Node> {
        final int x;
        final int y;
        final float fScore;

        Node(int x, int y, float fScore) {
            this.x = x;
            this.y = y;
            this.fScore = fScore;
        }

        @Override
        public int compareTo(Node o) {
            return Float.compare(this.fScore, o.fScore);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Node)) return false;
            Node n = (Node) o;
            return x == n.x && y == n.y;
        }

        @Override
        public int hashCode() {
            return 31 * x + y;
        }
    }
}