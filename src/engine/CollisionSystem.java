package engine;

import components.TilemapComponent;
import engine.collision.ColliderEntry;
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

    /** Entries grouped by owning GameObject for fast query. */
    private final Map<GameObject, ColliderEntry> entryByObject = new HashMap<>();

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
        if (obj == null || (dx == 0 && dy == 0)) return false;

        boolean slid = false;
        int origX = obj.getGameObject_XPos();
        int origY = obj.getGameObject_YPos();

        // ---- Test X movement (Y held at original) ----
        obj.setGameObject_YPos(origY);
        obj.setGameObject_XPos(origX + dx);
        updateEntryBox(obj);

        if (isOverlappingAny(obj) || isOnBlockedTile(obj)) {
            obj.setGameObject_XPos(origX); // revert X
            slid = true;
        }

        // ---- Test Y movement (with resolved X) ----
        int resolvedX = obj.getGameObject_XPos();
        obj.setGameObject_YPos(origY + dy);
        obj.setGameObject_XPos(resolvedX);
        updateEntryBox(obj);

        if (isOverlappingAny(obj) || isOnBlockedTile(obj)) {
            obj.setGameObject_YPos(origY); // revert Y
            slid = true;
        }

        // Final position update in spatial grid
        updateEntryBox(obj);
        return slid;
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
            if (!result.contains(other.obj) && box.overlaps(other.box)) {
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
            if (!result.contains(entry.obj) && box.overlaps(entry.box)) {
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
    // INTERNAL
    // ==========================================

    /**
     * Updates the bounding box of an already-registered entry to match
     * the object's current position (preserving width/height).
     */
    private void updateEntryBox(GameObject obj) {
        ColliderEntry entry = entryByObject.get(obj);
        if (entry == null) return;
        // Preserve width/height but reapply the collider's offset from the object position
        float oldW = entry.box.width;
        float oldH = entry.box.height;
        entry.box.x = obj.getGameObject_XPos() + entry.offsetX;
        entry.box.y = obj.getGameObject_YPos() + entry.offsetY;
        entry.box.width = oldW;
        entry.box.height = oldH;
    }

    /**
     * Returns true if the given object's bounding box overlaps any other
     * registered collider (excluding itself, and skipping triggers).
     */
    private boolean isOverlappingAny(GameObject obj) {
        ColliderEntry self = entryByObject.get(obj);
        if (self == null) return false;

        BoundingBox box = self.box;
        List<ColliderEntry> candidates = grid.getEntriesInRange(box);

        for (ColliderEntry other : candidates) {
            if (other.obj == obj) continue;
            if (other.isTrigger) continue; // skip triggers for solid collision
            if (box.overlaps(other.box)) return true;
        }
        return false;
    }

    /**
     * Returns true if the given object's bounding box overlaps a blocked
     * tile on the registered tilemap.
     */
    private boolean isOnBlockedTile(GameObject obj) {
        if (tilemap == null) return false;
        ColliderEntry entry = entryByObject.get(obj);
        if (entry == null) return false;

        BoundingBox box = entry.box;
        int tw = tilemap.getTileWidth();
        int th = tilemap.getTileHeight();
        int mapW = tilemap.getMapWidth();
        int mapH = tilemap.getMapHeight();
        if (tw <= 0 || th <= 0) return false;

        int minCol = (int) Math.floor(box.x / tw);
        int maxCol = (int) Math.floor((box.x + box.width - 1) / tw);
        int minRow = (int) Math.floor(box.y / th);
        int maxRow = (int) Math.floor((box.y + box.height - 1) / th);

        minCol = Math.max(0, minCol);
        maxCol = Math.min(mapW - 1, maxCol);
        minRow = Math.max(0, minRow);
        maxRow = Math.min(mapH - 1, maxRow);

        boolean[][] grid = tilemap.getCollisionGrid();
        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                if (col < grid.length && row < grid[col].length && grid[col][row]) return true;
            }
        }

        return false;
    }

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
