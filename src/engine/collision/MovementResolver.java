package engine.collision;

import components.TilemapComponent;
import engine.GameObject;
import engine.math.BoundingBox;
import java.util.ArrayList;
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
     * Thread-local reusable buffer for collision candidates.
     * Eliminates per-call ArrayList allocation in pushToContactX/Y.
     */
    private static final ThreadLocal<ArrayList<ColliderEntry>> candidatesPool =
        ThreadLocal.withInitial(ArrayList::new);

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

        // ---- Test X movement (Y held at original) ----
        obj.setGameObject_XPos(obj.getGameObject_XPos() + dx);
        updateEntryBox(entry, obj);

        int clampedX = pushToContactX(grid, tilemap, entry, dx, obj);
        if (clampedX != obj.getGameObject_XPos()) {
            obj.setGameObject_XPos(clampedX);
            updateEntryBox(entry, obj);
            slid = true;
        }

        // ---- Test Y movement (with resolved X) ----
        obj.setGameObject_YPos(obj.getGameObject_YPos() + dy);
        updateEntryBox(entry, obj);

        int clampedY = pushToContactY(grid, tilemap, entry, dy, obj);
        if (clampedY != obj.getGameObject_YPos()) {
            obj.setGameObject_YPos(clampedY);
            updateEntryBox(entry, obj);
            slid = true;
        }

        // Final position update in spatial grid — rebin so grid cells reflect new position
        updateEntryBox(entry, obj);
        grid.rebin(entry);
        return slid;
    }

    /**
     * Pushes the object's X position to exactly touch the nearest blocking
     * entity or tile edge, rather than fully reverting to the start position.
     * Returns the clamped X position.
     */
    private static int pushToContactX(SpatialGrid grid, TilemapComponent tilemap,
                                       ColliderEntry entry, int dx, GameObject obj) {
        BoundingBox selfBox = entry.box;
        int bestX = obj.getGameObject_XPos();

        // Check entity collision — find the closest blocking edge
        java.util.List<ColliderEntry> candidates = grid.getEntriesInRange(selfBox);
        for (ColliderEntry other : candidates) {
            if (other.obj == obj) continue;
            if (other.isTrigger) continue;
            if (!selfBox.overlaps(other.box)) continue;

            // Overlap detected — push to touching distance
            if (dx > 0) {
                // Moving right: push left edge to other's left edge minus self width
                int contactX = (int)(other.box.x - selfBox.width - entry.offsetX);
                if (contactX < bestX) bestX = contactX;
            } else if (dx < 0) {
                // Moving left: push left edge to other's right edge
                int contactX = (int)(other.box.x + other.box.width - entry.offsetX);
                if (contactX > bestX) bestX = contactX;
            }
        }

        // Check tilemap collision
        if (tilemap != null && TilemapCollider.isOnBlockedTile(tilemap, selfBox)) {
            int tw = tilemap.getTileWidth();
            int selfRight = (int)(selfBox.x + selfBox.width);
            if (dx > 0) {
                // Find the blocked tile's left edge
                int tileCol = (int)Math.floor((selfRight - 1) / tw);
                int contactX = tileCol * tw - (int)(selfBox.width + entry.offsetX);
                if (contactX < bestX) bestX = contactX;
            } else if (dx < 0) {
                // Find the blocked tile's right edge
                int tileCol = (int)Math.floor(selfBox.x / tw);
                int contactX = (tileCol + 1) * tw - (int)entry.offsetX;
                if (contactX > bestX) bestX = contactX;
            }
        }

        return bestX;
    }

    /**
     * Pushes the object's Y position to exactly touch the nearest blocking
     * entity or tile edge. Returns the clamped Y position.
     */
    private static int pushToContactY(SpatialGrid grid, TilemapComponent tilemap,
                                       ColliderEntry entry, int dy, GameObject obj) {
        BoundingBox selfBox = entry.box;
        int bestY = obj.getGameObject_YPos();

        // Check entity collision
        java.util.List<ColliderEntry> candidates = grid.getEntriesInRange(selfBox);
        for (ColliderEntry other : candidates) {
            if (other.obj == obj) continue;
            if (other.isTrigger) continue;
            if (!selfBox.overlaps(other.box)) continue;

            if (dy > 0) {
                // Moving down: push top to other's top minus self height
                int contactY = (int)(other.box.y - selfBox.height - entry.offsetY);
                if (contactY < bestY) bestY = contactY;
            } else if (dy < 0) {
                // Moving up: push top to other's bottom
                int contactY = (int)(other.box.y + other.box.height - entry.offsetY);
                if (contactY > bestY) bestY = contactY;
            }
        }

        // Check tilemap collision
        if (tilemap != null && TilemapCollider.isOnBlockedTile(tilemap, selfBox)) {
            int th = tilemap.getTileHeight();
            int selfBottom = (int)(selfBox.y + selfBox.height);
            if (dy > 0) {
                int tileRow = (int)Math.floor((selfBottom - 1) / th);
                int contactY = tileRow * th - (int)(selfBox.height + entry.offsetY);
                if (contactY < bestY) bestY = contactY;
            } else if (dy < 0) {
                int tileRow = (int)Math.floor(selfBox.y / th);
                int contactY = (tileRow + 1) * th - (int)entry.offsetY;
                if (contactY > bestY) bestY = contactY;
            }
        }

        return bestY;
    }

    /**
     * Returns true if the given entry's bounding box overlaps any other
     * registered collider (excluding itself, and skipping triggers).
     */
    @SuppressWarnings("unused")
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