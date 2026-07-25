package engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Engine-wide collision system with spatial grid partitioning.
 * <p>
 * Replaces the O(N²) entity-entity collision in {@link components.UIColliderComponent}
 * with an O(N) average approach: objects are binned into grid cells by bounding box,
 * and overlap checks only query the cell (and its neighbors) where an object resides.
 * </p>
 *
 * <h3>How to Use</h3>
 * <ol>
 *   <li>Each frame, call {@link #clear()} once to reset all registered colliders.</li>
 *   <li>For each collidable object, call {@link #registerCollider(GameObject, BoundingBox)}.</li>
 *   <li>Call {@link #resolveAll(List)} to resolve collisions for all registered objects,
 *       using per-axis sliding (preserving the existing behavior).</li>
 * </ol>
 *
 * <h3>Why a Spatial Grid?</h3>
 * <ul>
 *   <li>Fixed cell size (e.g. 128px) means each object only checks ~9 cells (its own + 8 neighbors)
 *       instead of every other object in the scene.</li>
 *   <li>Simple to implement and maintain — no tree rebalancing.</li>
 *   <li>Fast insertion and clearing (no allocation per frame if pooling).</li>
 * </ul>
 *
 * <h3>Thread Safety</h3>
 * <p>
 * {@code CollisionSystem} is <b>not</b> thread-safe. It should be called from the
 * main game thread only, during the collision resolution phase (after all scripts
 * have updated their positions but before rendering).
 * </p>
 */
public final class CollisionSystem {

    /** Default spatial grid cell size (pixels). */
    private static final int DEFAULT_CELL_SIZE = 128;

    /** The spatial grid: maps cell key ("col,row") to list of entries. */
    private final Map<String, List<Entry>> grid = new HashMap<>();

    /** Cell size in pixels. */
    private final int cellSize;

    /** Registered entries for this frame. */
    private final List<Entry> entries = new ArrayList<>();

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    public CollisionSystem() {
        this(DEFAULT_CELL_SIZE);
    }

    /**
     * Creates a collision system with the specified spatial grid cell size.
     *
     * @param cellSize width and height of each spatial grid cell in pixels
     */
    public CollisionSystem(int cellSize) {
        this.cellSize = Math.max(16, cellSize);
    }

    // ==========================================
    // FRAME LIFE CYCLE
    // ==========================================

    /**
     * Clears all registered colliders for the upcoming frame.
     * Must be called once per frame before {@link #registerCollider}.
     */
    public void clear() {
        grid.clear();
        entries.clear();
    }

    /**
     * Registers a GameObject and its world-space bounding box for collision
     * this frame. The object is binned into every grid cell its box overlaps.
     *
     * @param obj  the GameObject (used for per-axis slide resolution)
     * @param box  the world-space bounding box of the collider
     */
    public void registerCollider(GameObject obj, BoundingBox box) {
        if (obj == null || box == null) return;

        Entry entry = new Entry(obj, box);
        entries.add(entry);

        // Bin into all overlapping grid cells
        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);

        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                List<Entry> cell = grid.computeIfAbsent(key, k -> new ArrayList<>());
                cell.add(entry);
            }
        }
    }

    // ==========================================
    // RESOLUTION
    // ==========================================

    /**
     * Resolves collisions for all registered objects using per-axis sliding.
     * <p>
     * For each entry, tests X movement (with Y held at the entry's stored
     * previous Y), then tests Y movement (with the resolved X). This matches
     * the existing behavior in {@code UIColliderComponent.resolveEntityCollision()}.
     * </p>
     *
     * @param prevPositions map of GameObject -> its (prevX, prevY) position at
     *                      the start of the frame (before movement scripts ran)
     */
    public void resolveAll(Map<GameObject, int[]> prevPositions) {
        if (prevPositions == null) return;

        for (Entry entry : entries) {
            GameObject obj = entry.obj;
            int[] prev = prevPositions.get(obj);
            if (prev == null) continue;

            int currX = obj.getGameObject_XPos();
            int currY = obj.getGameObject_YPos();

            // --- Test X with Y held at frame-start ---
            obj.setGameObject_YPos(prev[1]);
            obj.setGameObject_XPos(currX);
            if (isOverlappingAny(obj)) {
                obj.setGameObject_XPos(prev[0]); // revert only X
            }

            // --- Test Y with resolved X ---
            int resolvedX = obj.getGameObject_XPos();
            obj.setGameObject_YPos(currY);
            obj.setGameObject_XPos(resolvedX);
            if (isOverlappingAny(obj)) {
                obj.setGameObject_YPos(prev[1]); // revert only Y
            }
        }
    }

    /**
     * Returns true if the given GameObject's bounding box overlaps any other
     * registered collider. Uses the spatial grid to query only neighbor cells.
     */
    private boolean isOverlappingAny(GameObject obj) {
        BoundingBox box = getBoxForObject(obj);
        if (box == null) return false;

        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);

        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                List<Entry> cell = grid.get(key);
                if (cell == null) continue;

                for (Entry other : cell) {
                    if (other.obj == obj) continue;
                    if (box.overlaps(other.box)) return true;
                }
            }
        }

        return false;
    }

    /**
     * Returns the bounding box for a given GameObject, or null if not registered.
     */
    private BoundingBox getBoxForObject(GameObject obj) {
        for (Entry e : entries) {
            if (e.obj == obj) return e.box;
        }
        return null;
    }

    // ==========================================
    // PUBLIC QUERIES
    // ==========================================

    /**
     * Checks whether a specific point overlaps any registered collider.
     * Used by UI systems for mouse-over detection.
     *
     * @param px world-space x
     * @param py world-space y
     * @return true if the point is inside any registered bounding box
     */
    public boolean isPointOverlapping(float px, float py) {
        int col = (int) (px / cellSize);
        int row = (int) (py / cellSize);
        String key = col + "," + row;

        List<Entry> cell = grid.get(key);
        if (cell == null) return false;

        for (Entry entry : cell) {
            if (entry.box.containsPoint(px, py)) return true;
        }
        return false;
    }

    /**
     * Returns all GameObjects whose bounding box overlaps the given point.
     *
     * @param px world-space x
     * @param py world-space y
     * @return list of overlapping GameObjects (never null)
     */
    public List<GameObject> queryPoint(float px, float py) {
        List<GameObject> result = new ArrayList<>();
        int col = (int) (px / cellSize);
        int row = (int) (py / cellSize);
        String key = col + "," + row;

        List<Entry> cell = grid.get(key);
        if (cell == null) return result;

        for (Entry entry : cell) {
            if (entry.box.containsPoint(px, py)) {
                result.add(entry.obj);
            }
        }
        return result;
    }

    /**
     * Returns all GameObjects whose bounding box overlaps the given box.
     *
     * @param box the query bounding box
     * @return list of overlapping GameObjects (never null)
     */
    public List<GameObject> queryBox(BoundingBox box) {
        List<GameObject> result = new ArrayList<>();
        if (box == null) return result;

        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);

        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                List<Entry> cell = grid.get(key);
                if (cell == null) continue;

                for (Entry entry : cell) {
                    if (!result.contains(entry.obj) && box.overlaps(entry.box)) {
                        result.add(entry.obj);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns the total number of registered entries this frame.
     */
    public int getEntryCount() {
        return entries.size();
    }

    // ==========================================
    // INTERNAL ENTRY
    // ==========================================

    /**
     * Binds a GameObject to its current frame's bounding box.
     */
    private static final class Entry {
        final GameObject obj;
        final BoundingBox box;

        Entry(GameObject obj, BoundingBox box) {
            this.obj = obj;
            this.box = box;
        }
    }
}
