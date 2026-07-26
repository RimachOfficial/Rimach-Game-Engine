package engine.math;

/**
 * Represents an axis-aligned rectangle used for spatial boundary checks
 * such as collision detection and point containment.
 * 
 * <p>This is a pure geometry value object with no dependencies on game
 * components or engine systems.</p>
 */
public class BoundingBox {

    /** The x-coordinate of the top-left corner (world space). */
    public float x;

    /** The y-coordinate of the top-left corner (world space). */
    public float y;

    /** The width of the box (extends to the right). */
    public float width;

    /** The height of the box (extends downward). */
    public float height;

    /**
     * Creates a bounding box with the given position and size.
     *
     * @param x      the top-left x-coordinate
     * @param y      the top-left y-coordinate
     * @param width  the width of the box
     * @param height the height of the box
     */
    public BoundingBox(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * Returns the x-coordinate of the right edge.
     */
    public float getRight() {
        return x + width;
    }

    /**
     * Returns the y-coordinate of the bottom edge.
     */
    public float getBottom() {
        return y + height;
    }

    /**
     * Checks whether this box overlaps (intersects) another bounding box.
     * Two boxes overlap when they share any area — touching edges count as overlap.
     *
     * @param other the other bounding box to test against
     * @return true if the boxes overlap or touch
     */
    public boolean overlaps(BoundingBox other) {
        if (other == null) return false;

        return x < other.x + other.width &&
               x + width > other.x &&
               y < other.y + other.height &&
               y + height > other.y;
    }

    /**
     * Checks whether this box overlaps or touches another bounding box, using
     * inclusive edge comparison so that boxes whose edges are exactly adjacent
     * are considered overlapping.
     * <p>
     * Use this for contact/trigger detection where touching entities should be
     * considered "in contact". Use the stricter {@link #overlaps(BoundingBox)}
     * for movement resolution to prevent objects from interpenetrating.
     * </p>
     *
     * @param other the other bounding box to test against
     * @return true if the boxes overlap or touch (inclusive edges)
     */
    public boolean overlapsInclusive(BoundingBox other) {
        if (other == null) return false;

        return x <= other.x + other.width &&
               x + width >= other.x &&
               y <= other.y + other.height &&
               y + height >= other.y;
    }

    /**
     * Checks whether this box contains the given point.
     *
     * @param px the x-coordinate of the point
     * @param py the y-coordinate of the point
     * @return true if the point lies inside or on the edge of this box
     */
    public boolean containsPoint(float px, float py) {
        return px >= x && px <= x + width &&
               py >= y && py <= y + height;
    }

    /**
     * Creates a new bounding box shifted by the given offsets.
     * The original box is not modified.
     *
     * @param dx the horizontal offset
     * @param dy the vertical offset
     * @return a new BoundingBox at the shifted position
     */
    public BoundingBox movedBy(float dx, float dy) {
        return new BoundingBox(x + dx, y + dy, width, height);
    }

    // ==========================================
    // TILE RANGE
    // ==========================================

    /**
     * Simple value object representing a range of tile coordinates.
     * Returned by {@link #toTileRange(float)}.
     */
    public static final class TileRange {
        public final int minCol;
        public final int minRow;
        public final int maxCol;
        public final int maxRow;

        public TileRange(int minCol, int minRow, int maxCol, int maxRow) {
            this.minCol = minCol;
            this.minRow = minRow;
            this.maxCol = maxCol;
            this.maxRow = maxRow;
        }
    }

    /**
     * Computes the tile-column and tile-row range that this bounding box
     * overlaps, given a tile size in pixels.
     * <p>
     * Uses {@link Math#floor} to handle negative coordinates correctly.
     * The result is unclamped — callers should clamp to their grid bounds.
     * </p>
     *
     * @param tileSize the pixel size of each tile (must be > 0)
     * @return the range of tile coordinates this box overlaps
     */
    public TileRange toTileRange(float tileSize) {
        if (tileSize <= 0) return new TileRange(0, 0, 0, 0);
        int minCol = (int) Math.floor(x / tileSize);
        int maxCol = (int) Math.floor((x + width - 1) / tileSize);
        int minRow = (int) Math.floor(y / tileSize);
        int maxRow = (int) Math.floor((y + height - 1) / tileSize);
        return new TileRange(minCol, minRow, maxCol, maxRow);
    }

    @Override
    public String toString() {
        return String.format("BoundingBox[x=%.1f, y=%.1f, w=%.1f, h=%.1f]", x, y, width, height);
    }
}