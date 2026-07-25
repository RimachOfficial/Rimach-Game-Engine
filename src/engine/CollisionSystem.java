package engine;

import components.TilemapComponent;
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

    /** Default spatial grid cell size (pixels). */
    private static final int DEFAULT_CELL_SIZE = 128;

    /** The spatial grid: maps cell key ("col,row") to list of entries. */
    private final Map<String, List<Entry>> grid = new HashMap<>();

    /** Cell size in pixels. */
    private final int cellSize;

    /** Registered entries for this frame. */
    private final List<Entry> entries = new ArrayList<>();

    /** Optional tilemap for tilemap collision. */
    private TilemapComponent tilemap;

    /** Entries grouped by owning GameObject for fast query. */
    private final Map<GameObject, Entry> entryByObject = new HashMap<>();

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    public CollisionSystem() {
        this(DEFAULT_CELL_SIZE);
    }

    public CollisionSystem(int cellSize) {
        this.cellSize = Math.max(16, cellSize);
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

        Entry entry = new Entry(obj, box, isTrigger);
        entries.add(entry);
        entryByObject.put(obj, entry);

        binEntry(entry);
    }

    /**
     * Unregisters a GameObject. Call when an object is removed from the scene mid-frame.
     */
    public void unregisterCollider(GameObject obj) {
        Entry entry = entryByObject.remove(obj);
        if (entry != null) {
            entries.remove(entry);
            // Grid still has stale references — we'll rebuild when needed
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
     * <p>
     * Use this for trigger/event detection (damage, coin collection, etc.).
     * </p>
     */
    public List<GameObject> getOverlapping(GameObject obj) {
        List<GameObject> result = new ArrayList<>();
        Entry self = entryByObject.get(obj);
        if (self == null) return result;

        BoundingBox box = self.box;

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
                    if (!result.contains(other.obj) && box.overlaps(other.box)) {
                        result.add(other.obj);
                    }
                }
            }
        }

        return result;
    }

    /**
     * Returns the bounding box of a registered GameObject, or null.
     */
    public BoundingBox getBoundingBox(GameObject obj) {
        Entry entry = entryByObject.get(obj);
        return entry != null ? entry.box : null;
    }

    /**
     * Checks whether a world-space point overlaps any registered collider.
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
        Entry entry = entryByObject.get(obj);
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
     * registered collider (excluding itself).
     */
    private boolean isOverlappingAny(GameObject obj) {
        Entry self = entryByObject.get(obj);
        if (self == null) return false;

        BoundingBox box = self.box;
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
                    if (other.isTrigger) continue; // skip triggers for solid collision
                    if (box.overlaps(other.box)) return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns true if the given object's bounding box overlaps a blocked
     * tile on the registered tilemap.
     * <p>
     * Uses tile-range overlap rather than point sampling to avoid OOB false-positives
     * at map edges when the collider extends beyond the map boundary.
     * </p>
     */
    private boolean isOnBlockedTile(GameObject obj) {
        if (tilemap == null) return false;
        Entry entry = entryByObject.get(obj);
        if (entry == null) return false;

        BoundingBox box = entry.box;
        int tw = tilemap.getTileWidth();
        int th = tilemap.getTileHeight();
        int mapW = tilemap.getMapWidth();
        int mapH = tilemap.getMapHeight();
        if (tw <= 0 || th <= 0) return false;

        // Determine tile columns and rows that the bounding box overlaps.
        // Use floor for the min (left/top) and ceil-1 for the max (right/bottom)
        // so that any pixel touching a tile counts as overlapping it.
        int minCol = (int) Math.floor(box.x / tw);
        int maxCol = (int) Math.floor((box.x + box.width - 1) / tw);
        int minRow = (int) Math.floor(box.y / th);
        int maxRow = (int) Math.floor((box.y + box.height - 1) / th);

        // Clamp to valid map tile range — don't treat OOB as blocked;
        // the map boundary IS the world boundary.
        minCol = Math.max(0, minCol);
        maxCol = Math.min(mapW - 1, maxCol);
        minRow = Math.max(0, minRow);
        maxRow = Math.min(mapH - 1, maxRow);

        // Check each tile in the overlapping range
        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                // Convert tile center to world position to avoid edge rounding issues
                float worldX = col * tw;
                float worldY = row * th;
                if (tilemap.isBlocked(worldX, worldY)) return true;
            }
        }

        return false;
    }

    /**
     * Bins an entry into the spatial grid based on its current bounding box.
     */
    private void binEntry(Entry entry) {
        BoundingBox box = entry.box;
        int minCol = (int) (box.x / cellSize);
        int minRow = (int) (box.y / cellSize);
        int maxCol = (int) ((box.x + box.width - 1) / cellSize);
        int maxRow = (int) ((box.y + box.height - 1) / cellSize);
        for (int col = minCol; col <= maxCol; col++) {
            for (int row = minRow; row <= maxRow; row++) {
                String key = col + "," + row;
                grid.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
            }
        }
    }

    // ==========================================
    // INTERNAL ENTRY
    // ==========================================

    private static final class Entry {
        final GameObject obj;
        final BoundingBox box;
        /** Offset between the object's raw position and the bounding box top-left. */
        final float offsetX;
        final float offsetY;
        final boolean isTrigger;
        Entry(GameObject obj, BoundingBox box, boolean isTrigger) {
            this.obj = obj;
            this.box = box;
            this.isTrigger = isTrigger;
            // Derive offset from the difference between the pre-adjusted box and the object position
            this.offsetX = box.x - obj.getGameObject_XPos();
            this.offsetY = box.y - obj.getGameObject_YPos();
        }
    }
}