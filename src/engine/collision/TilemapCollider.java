package engine.collision;

import components.TilemapComponent;
import engine.math.BoundingBox;

/**
 * Tilemap collision detection utilities.
 * <p>
 * Extracted from {@link engine.CollisionSystem#isOnBlockedTile(GameObject)}
 * to decouple the collision system from {@link TilemapComponent}.
 * </p>
 */
public final class TilemapCollider {

    private TilemapCollider() {}

    /**
     * Returns true if the given bounding box overlaps any blocked tile
     * on the specified tilemap.
     *
     * @param tilemap the tilemap to check against (may be null)
     * @param box     the world-space bounding box to test
     * @return true if any tile under the box is blocked
     */
    public static boolean isOnBlockedTile(TilemapComponent tilemap, BoundingBox box) {
        if (tilemap == null || box == null) return false;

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
}