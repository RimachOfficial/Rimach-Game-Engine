package engine.pathfinding;

import engine.Pathfinding.WalkableCallback;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Multi-source BFS distance field for efficient horde pathfinding.
 * <p>
 * Computes a distance map from all source cells (player positions) outward
 * across the walkable grid. Each enemy follows the gradient downhill — O(1)
 * per enemy per frame, independent of enemy count.
 * </p>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * // 1. Compute (call once after all players have moved)
 * FlowField field = FlowField.compute(playerGridCells, isWalkable, gridWidth, gridHeight);
 *
 * // 2. Sample gradient
 * Direction dir = field.getDirection(fromGridX, fromGridY);
 * if (dir != null) { moveToward(dir.dx, dir.dy); }
 * }</pre>
 *
 * <p>Thread safety: not thread-safe. Compute and query from the same (sim) thread.</p>
 */
public final class FlowField {

    /** Sentinel value meaning "unreachable" or "not yet computed". */
    public static final int INF = Integer.MAX_VALUE / 2;

    private final int[][] distance;
    private final int width;
    private final int height;
    private boolean valid;

    // ==========================================
    // DIRECTION
    // ==========================================

    /**
     * Cardinal direction with delta coordinates.
     * dx and dy are in grid-cell units (not pixels).
     */
    public enum Dir {
        N(0, -1), S(0, 1), W(-1, 0), E(1, 0);
        public final int dx, dy;
        Dir(int dx, int dy) { this.dx = dx; this.dy = dy; }
    }

    // ==========================================
    // CONSTRUCT
    // ==========================================

    private FlowField(int width, int height) {
        this.width = width;
        this.height = height;
        this.distance = new int[width][height];
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                distance[x][y] = INF;
            }
        }
        this.valid = false;
    }

    // ==========================================
    // COMPUTE (multi-source BFS)
    // ==========================================

    /**
     * Builds a distance field via multi-source BFS.
     * <p>
     * All {@code sourceCells} are distance 0. The BFS expands 4-directionally
     * through walkable cells. Blocked/out-of-bounds cells retain INF.
     * </p>
     *
     * @param sourceCells grid-cell positions of all players (or any targets)
     * @param isWalkable  callback: true = traversable
     * @param gridWidth   width in cells
     * @param gridHeight  height in cells
     * @return the computed flow field, or {@code null} if no sources
     */
    public static FlowField compute(List<int[]> sourceCells,
                                    WalkableCallback isWalkable,
                                    int gridWidth, int gridHeight) {
        if (sourceCells == null || sourceCells.isEmpty()) return null;
        if (gridWidth <= 0 || gridHeight <= 0) return null;

        FlowField ff = new FlowField(gridWidth, gridHeight);
        Deque<int[]> queue = new ArrayDeque<>();

        // Seed all source cells
        for (int[] src : sourceCells) {
            int sx = src[0];
            int sy = src[1];
            if (sx < 0 || sx >= gridWidth || sy < 0 || sy >= gridHeight) continue;
            if (isWalkable != null && !isWalkable.isWalkable(sx, sy)) continue;
            if (ff.distance[sx][sy] == INF) {
                ff.distance[sx][sy] = 0;
                queue.addLast(new int[]{sx, sy});
            }
        }

        if (queue.isEmpty()) {
            ff.valid = true;
            return ff; // no reachable sources – field is all INF = no gradient
        }

        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};

        while (!queue.isEmpty()) {
            int[] cur = queue.removeFirst();
            int cx = cur[0];
            int cy = cur[1];
            int nextDist = ff.distance[cx][cy] + 1;

            for (int i = 0; i < 4; i++) {
                int nx = cx + dx[i];
                int ny = cy + dy[i];
                if (nx < 0 || nx >= gridWidth || ny < 0 || ny >= gridHeight) continue;
                if (ff.distance[nx][ny] != INF) continue;
                if (isWalkable != null && !isWalkable.isWalkable(nx, ny)) continue;
                ff.distance[nx][ny] = nextDist;
                queue.addLast(new int[]{nx, ny});
            }
        }

        ff.valid = true;
        return ff;
    }

    // ==========================================
    // QUERY
    // ==========================================

    /**
     * Returns the direction to move downhill from {@code (gx, gy)}.
     * Picks the neighbor with the lowest distance value.
     * Ties are broken: E > N > S > W preference (arbitrary but deterministic).
     *
     * @param gx grid-cell x
     * @param gy grid-cell y
     * @return direction to move, or {@code null} if at source (dist == 0),
     *         or unreachable (dist == INF), or out of bounds
     */
    public Dir getDirection(int gx, int gy) {
        if (!valid) return null;
        if (gx < 0 || gx >= width || gy < 0 || gy >= height) return null;
        int d = distance[gx][gy];
        if (d == INF || d == 0) return null; // unreachable or already at source

        // Check 4 neighbors, pick the one with lowest distance
        Dir best = null;
        int bestDist = d;

        // Check E, N, S, W (order affects tie-breaking)
        if (gx + 1 < width) {
            int nd = distance[gx + 1][gy];
            if (nd < bestDist) { bestDist = nd; best = Dir.E; }
        }
        if (gy - 1 >= 0) {
            int nd = distance[gx][gy - 1];
            if (nd < bestDist) { bestDist = nd; best = Dir.N; }
        }
        if (gy + 1 < height) {
            int nd = distance[gx][gy + 1];
            if (nd < bestDist) { bestDist = nd; best = Dir.S; }
        }
        if (gx - 1 >= 0) {
            int nd = distance[gx - 1][gy];
            if (nd < bestDist) { bestDist = nd; best = Dir.W; }
        }

        return best;
    }

    /**
     * Returns the distance from cell {@code (gx, gy)} to the nearest player,
     * or {@link #INF} if unreachable / out of bounds.
     */
    public int getDistance(int gx, int gy) {
        if (!valid) return INF;
        if (gx < 0 || gx >= width || gy < 0 || gy >= height) return INF;
        return distance[gx][gy];
    }

    /** Whether this field has been computed and is ready for queries. */
    public boolean isValid() { return valid; }

    /** Width in cells. */
    public int getWidth() { return width; }

    /** Height in cells. */
    public int getHeight() { return height; }
}
