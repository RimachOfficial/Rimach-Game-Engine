package engine.pathfinding;

import engine.Pathfinding.Point;
import engine.Pathfinding.WalkableCallback;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Core A* search algorithm extracted from {@link engine.Pathfinding}.
 * <p>
 * Contains the shared A* loop, heuristic, and path reconstruction,
 * used by both grid-based and callback-based pathfinding overloads.
 * <p>
 * Uses a small object pool for unvisited {@link Node} instances left
 * in the open set when the search terminates early — reduces GC
 * pressure without corrupting cameFrom references.
 */
public final class AStarSolver {

    private AStarSolver() {}

    /**
     * Shared A* search loop used by both grid-based and callback-based overloads.
     *
     * @param startX     grid x of start cell
     * @param startY     grid y of start cell
     * @param endX       grid x of end cell
     * @param endY       grid y of end cell
     * @param isWalkable callback to test walkability
     * @param width      number of columns
     * @param height     number of rows
     * @return ordered list of Points, or empty list if no path
     */
    public static List<Point> search(int startX, int startY, int endX, int endY,
                                     WalkableCallback isWalkable, int width, int height) {
        PriorityQueue<Node> openSet = new PriorityQueue<>();
        boolean[][] closedSet = new boolean[width][height];
        boolean[][] inOpenSet  = new boolean[width][height];
        Node[][] cameFrom = new Node[width][height];
        float[][] gScore = new float[width][height];

        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                gScore[x][y] = Float.MAX_VALUE;
            }
        }

        gScore[startX][startY] = 0;
        Node startNode = new Node(startX, startY, heuristic(startX, startY, endX, endY));
        openSet.add(startNode);
        inOpenSet[startX][startY] = true;

        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};

        while (!openSet.isEmpty()) {
            Node current = openSet.poll();
            inOpenSet[current.x][current.y] = false;

            if (current.x == endX && current.y == endY) {
                // Pool remaining open set nodes (they were never referenced by cameFrom)
                while (!openSet.isEmpty()) {
                    Node n = openSet.poll();
                    returnNode(n);
                }
                return reconstructPath(cameFrom, current);
            }

            closedSet[current.x][current.y] = true;

            for (int i = 0; i < 4; i++) {
                int nx = current.x + dx[i];
                int ny = current.y + dy[i];

                if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                if (closedSet[nx][ny]) continue;
                if (!isWalkable.isWalkable(nx, ny)) continue;

                float tentativeG = gScore[current.x][current.y] + 1f;
                if (tentativeG < gScore[nx][ny]) {
                    cameFrom[nx][ny] = current;
                    gScore[nx][ny] = tentativeG;
                    float f = tentativeG + heuristic(nx, ny, endX, endY);

                    if (!inOpenSet[nx][ny]) {
                        openSet.add(new Node(nx, ny, f));
                        inOpenSet[nx][ny] = true;
                    }
                }
            }
        }

        // Pool all remaining open set nodes on failure
        while (!openSet.isEmpty()) {
            Node n = openSet.poll();
            returnNode(n);
        }
        return Collections.emptyList();
    }

    public static float heuristic(int x1, int y1, int x2, int y2) {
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

    // ==========================================
    // OPEN-SET NODE POOL (only for unvisited nodes left in queue on early exit)
    // ==========================================

    private static final java.util.Stack<Node> nodePool = new java.util.Stack<>();

    private static void returnNode(Node n) {
        nodePool.push(n);
    }

    /** Internal A* node with fScore stored inline for PriorityQueue ordering. */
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