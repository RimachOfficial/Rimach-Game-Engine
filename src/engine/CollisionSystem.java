package engine;

import components.TilemapComponent;
import engine.collision.ColliderEntry;
import engine.collision.MovementResolver;
import engine.collision.SpatialGrid;
import engine.math.BoundingBox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Engine-wide collision system with spatial grid partitioning.
 * <p>
 * All collision flows through this class — entity-entity, tilemap, and
 * per-axis slide movement. Scripts never do collision math directly.
 * </p>
 *
 * <p>Internally delegates grid partitioning to {@link SpatialGrid} and
 * uses {@link ColliderEntry} for registered colliders.
 * </p>
 *
 * <h3>How to Use</h3>
 * <ol>
 *   <li>Each frame, call {@link #clear()} once to reset registered colliders.</li>
 *   <li>For each collidable object, call {@link #registerCollider(GameObject, BoundingBox)}.</li>
 *   <li>To move an object: call {@link #moveAndCollide(GameObject, int, int)} — this
 *       performs per-axis slide against both tilemap and other entities.</li>
 *   <li>To check overlaps (triggers/damage): call {@link #getOverlapping(GameObject)}.</li>
 * </ol>
 *
 * <h3>Thread Safety</h3>
 * <p>
 * Not thread-safe. Called from the main game thread only.
 * </p>
 */
public final class CollisionSystem {

    /** The spatial grid for partitioning. */
    private final SpatialGrid grid;

    /** Registered entries for this frame. */
    private final List<ColliderEntry> entries = new ArrayList<>();

    /** Optional tilemap for tilemap collision. */
    private TilemapComponent tilemap;

    /** Entries grouped by owning GameObject for fast query. Package-private for MovementResolver. */
    final Map<GameObject, ColliderEntry> entryByObject = new HashMap<>();

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    public CollisionSystem() {
        this.grid = new SpatialGrid();
    }

    public CollisionSystem(int cellSize) {
        this.grid = new SpatialGrid(cellSize);
    }

    // ==========================================
    // TILEMAP REGISTRATION
    // ==========================================

    /**
     * Registers a tilemap component for tile collision.
     * Set to null to disable tile collision.
     */
    public void setTilemap(TilemapComponent tm) {
        this.tilemap = tm;
    }

    /** Returns the registered tilemap, or null if none. */
    public TilemapComponent getTilemap() {
        return tilemap;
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
        entryByObject.clear();
    }

    /**
     * Registers a GameObject and its world-space bounding box for collision
     * this frame. The object is binned into every grid cell its box overlaps.
     * <p>
     * Typically called from a component's EarlyUpdate().
     *
     * @param obj  the GameObject
     * @param box  the world-space bounding box of the collider
     */
    public void registerCollider(GameObject obj, BoundingBox box) {
        registerCollider(obj, box, false);
    }

    public void registerCollider(GameObject obj, BoundingBox box, boolean isTrigger) {
        if (obj == null || box == null) return;

        ColliderEntry entry = new ColliderEntry(obj, box, isTrigger);
        entries.add(entry);
        entryByObject.put(obj, entry);

        grid.bin(entry);
    }

    /**
     * Unregisters a GameObject. Call when an object is removed from the scene mid-frame.
     */
    public void unregisterCollider(GameObject obj) {
        ColliderEntry entry = entryByObject.remove(obj);
        if (entry != null) {
            entries.remove(entry);
        }
    }

    // ==========================================
    // CORE: moveAndCollide
    // ==========================================

    /**
     * Moves the given GameObject by (dx, dy) with per-axis slide against
     * both the tilemap and other registered colliders.
     * <p>
     * Also updates the bounding box in the spatial grid after movement.
     * This is the single entry point for all movement in the engine.
     * </p>
     *
     * @param obj the GameObject to move
     * @param dx  desired X displacement (pixels)
     * @param dy  desired Y displacement (pixels)
     */
    public boolean moveAndCollide(GameObject obj, int dx, int dy) {
        return MovementResolver.resolveMovement(obj, dx, dy, grid, tilemap, entryByObject);
    }

    // ==========================================
    // MANUAL POSITION SYNC
    // ==========================================

    /**
     * Re-synchronises the collision system with a GameObject that has been
     * moved directly via {@code setGameObject_XPos()/setGameObject_YPos()}
     * (bypassing {@link #moveAndCollide}).
     * <p>
     * Call this after any direct position change to keep the spatial grid
     * and bounding box in sync. Without this, subsequent {@link #getOverlapping}
     * queries will use stale positions.
     * </p>
     *
     * @param obj the GameObject whose collider position should be updated
     */
    public void syncColliderPosition(GameObject obj) {
        ColliderEntry entry = entryByObject.get(obj);
        if (entry == null) return;
        entry.box.x = obj.getGameObject_XPos() + entry.offsetX;
        entry.box.y = obj.getGameObject_YPos() + entry.offsetY;
        grid.rebin(entry);
    }

    // ==========================================
    // QUERIES
    // ==========================================

    /**
     * Returns all registered GameObjects whose bounding box overlaps the
     * given object's bounding box. Excludes the object itself.
     */
    public List<GameObject> getOverlapping(GameObject obj) {
        List<GameObject> result = new ArrayList<>();
        ColliderEntry self = entryByObject.get(obj);
        if (self == null) return result;

        BoundingBox box = self.box;
        List<ColliderEntry> candidates = grid.getEntriesInRange(box);

        for (ColliderEntry other : candidates) {
            if (other.obj == obj) continue;
            if (!result.contains(other.obj) && box.overlapsInclusive(other.box)) {
                result.add(other.obj);
            }
        }

        return result;
    }

    /**
     * Returns the bounding box of a registered GameObject, or null.
     */
    public BoundingBox getBoundingBox(GameObject obj) {
        ColliderEntry entry = entryByObject.get(obj);
        return entry != null ? entry.box : null;
    }

    /**
     * Checks whether a world-space point overlaps any registered collider.
     */
    public boolean isPointOverlapping(float px, float py) {
        List<ColliderEntry> candidates = getEntriesInCell(px, py);
        for (ColliderEntry entry : candidates) {
            if (entry.box.containsPoint(px, py)) return true;
        }
        return false;
    }

    /**
     * Returns all GameObjects whose bounding box overlaps the given point.
     */
    public List<GameObject> queryPoint(float px, float py) {
        List<GameObject> result = new ArrayList<>();
        List<ColliderEntry> candidates = getEntriesInCell(px, py);
        for (ColliderEntry entry : candidates) {
            if (entry.box.containsPoint(px, py)) {
                result.add(entry.obj);
            }
        }
        return result;
    }

    /**
     * Returns all GameObjects whose bounding box overlaps the given box.
     */
    public List<GameObject> queryBox(BoundingBox box) {
        List<GameObject> result = new ArrayList<>();
        if (box == null) return result;
        List<ColliderEntry> candidates = grid.getEntriesInRange(box);
        for (ColliderEntry entry : candidates) {
            if (!result.contains(entry.obj) && box.overlapsInclusive(entry.box)) {
                result.add(entry.obj);
            }
        }
        return result;
    }

    /** Returns the number of registered entries this frame. */
    public int getEntryCount() {
        return entries.size();
    }

    // ==========================================
    // RADIUS QUERY (for light shadow extrusion)
    // ==========================================

    /**
     * Returns all registered colliders whose bounding box overlaps the
     * circle defined by (worldX, worldY, radius).
     * <p>
     * First queries the spatial grid for entries in the bounding box
     * that encloses the circle, then filters to those whose box actually
     * overlaps the circular area. This ensures no collider whose box is
     * partially inside the light radius is missed due to cell-boundary
     * misalignment.
     * </p>
     *
     * @param worldX center x of the circle in world space
     * @param worldY center y of the circle in world space
     * @param radius radius of the circle in world pixels
     * @return list of collider entries that intersect the circle
     */
    public List<ColliderEntry> getEntriesInRadius(float worldX, float worldY, float radius) {
        // Broad phase: query grid via bounding box that encloses the circle
        BoundingBox queryBox = new BoundingBox(worldX - radius, worldY - radius, radius * 2, radius * 2);
        List<ColliderEntry> candidates = grid.getEntriesInRange(queryBox);

        // Narrow phase: circle-box overlap test
        List<ColliderEntry> result = new ArrayList<>();
        for (ColliderEntry entry : candidates) {
            if (circleOverlapsBox(worldX, worldY, radius, entry.box)) {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * Circle vs AABB overlap test.
     * Finds the closest point on the AABB to the circle center,
     * then checks if the distance-squared is less than or equal to radius-squared.
     */
    private static boolean circleOverlapsBox(float cx, float cy, float r, BoundingBox box) {
        float closestX = Math.max(box.x, Math.min(cx, box.x + box.width));
        float closestY = Math.max(box.y, Math.min(cy, box.y + box.height));
        float dx = cx - closestX;
        float dy = cy - closestY;
        return (dx * dx + dy * dy) <= (r * r);
    }

    // ==========================================
    // INTERNAL
    // ==========================================

    /**
     * Helper for point queries that gets all entries in the cell containing (px, py).
     */
    private List<ColliderEntry> getEntriesInCell(float px, float py) {
        int cs = grid.getCellSize();
        int col = (int) (px / cs);
        int row = (int) (py / cs);
        BoundingBox cellBox = new BoundingBox(col * cs, row * cs, cs, cs);
        return grid.getEntriesInRange(cellBox);
    }
}