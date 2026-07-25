package engine.collision;

import components.TilemapComponent;
import engine.GameObject;
import engine.math.BoundingBox;
import java.util.Map;

/**
 * Per-axis slide movement resolver for entity collision.
 * <p>
 * Extracted from the movement resolution logic in {@link engine.CollisionSystem}.
 * Operates on the collision system's registered entries via the provided maps.
 * </p>
 */
public final class MovementResolver {

    private MovementResolver() {}

    /**
     * Attempts to move the given GameObject by (dx, dy) with per-axis slide
     * against both registered colliders and the tilemap.
     * <p>
     * Tests X movement first, reverting on collision. Then tests Y movement
     * with the resolved X position. Updates the entry box in the spatial grid
     * after each axis test.
     * </p>
     *
     * @param obj           the GameObject to move
     * @param dx            desired X displacement (pixels)
     * @param dy            desired Y displacement (pixels)
     * @param grid          the spatial grid for entity collision lookups
     * @param tilemap       the tilemap for tile collision (may be null)
     * @param entryByObject map from GameObject to its ColliderEntry
     * @return true if the movement was clamped (slid against something)
     */
    public static boolean resolveMovement(GameObject obj, int dx, int dy,
                                           SpatialGrid grid, TilemapComponent tilemap,
                                           Map<GameObject, ColliderEntry> entryByObject) {
        if (obj == null || (dx == 0 && dy == 0)) return false;

        // If the object is not registered as a collider, move directly with no collision checks
        ColliderEntry entry = entryByObject.get(obj);
        if (entry == null) {
            obj.setGameObject_XPos(obj.getGameObject_XPos() + dx);
            obj.setGameObject_YPos(obj.getGameObject_YPos() + dy);
            return false;
        }

        boolean slid = false;
        int origX = obj.getGameObject_XPos();
        int origY = obj.getGameObject_YPos();

        // ---- Test X movement (Y held at original) ----
        obj.setGameObject_YPos(origY);
        obj.setGameObject_XPos(origX + dx);
        updateEntryBox(entry, obj);

        if (isOverlappingAny(grid, entry) || TilemapCollider.isOnBlockedTile(tilemap, entry.box)) {
            obj.setGameObject_XPos(origX); // revert X
            slid = true;
        }

        // ---- Test Y movement (with resolved X) ----
        int resolvedX = obj.getGameObject_XPos();
        obj.setGameObject_YPos(origY + dy);
        updateEntryBox(entry, obj);

        if (isOverlappingAny(grid, entry) || TilemapCollider.isOnBlockedTile(tilemap, entry.box)) {
            obj.setGameObject_YPos(origY); // revert Y
            slid = true;
        }

        // Final position update in spatial grid
        updateEntryBox(entry, obj);
        return slid;
    }

    /**
     * Returns true if the given entry's bounding box overlaps any other
     * registered collider (excluding itself, and skipping triggers).
     */
    private static boolean isOverlappingAny(SpatialGrid grid, ColliderEntry self) {
        BoundingBox box = self.box;
        java.util.List<ColliderEntry> candidates = grid.getEntriesInRange(box);

        for (ColliderEntry other : candidates) {
            if (other.obj == self.obj) continue;
            if (other.isTrigger) continue;
            if (box.overlaps(other.box)) return true;
        }
        return false;
    }

    /**
     * Updates the bounding box of an entry to match the object's current position,
     * preserving width/height and applying the collider's stored offset.
     */
    private static void updateEntryBox(ColliderEntry entry, GameObject obj) {
        float oldW = entry.box.width;
        float oldH = entry.box.height;
        entry.box.x = obj.getGameObject_XPos() + entry.offsetX;
        entry.box.y = obj.getGameObject_YPos() + entry.offsetY;
        entry.box.width = oldW;
        entry.box.height = oldH;
    }
}