package engine.math;

/**
 * Static geometry and spatial utility methods.
 * <p>
 * Consolidates common geometry operations such as AABB overlap checks,
 * distance calculations, and coordinate space conversions.
 * </p>
 */
public final class GeometryUtils {

    private GeometryUtils() {}

    /**
     * Returns true if two axis-aligned rectangles overlap.
     * Touching edges are considered overlapping.
     *
     * @param ax  first rectangle left
     * @param ay  first rectangle top
     * @param aw  first rectangle width
     * @param ah  first rectangle height
     * @param bx  second rectangle left
     * @param by  second rectangle top
     * @param bw  second rectangle width
     * @param bh  second rectangle height
     * @return true if the rectangles overlap
     */
    public static boolean overlaps(float ax, float ay, float aw, float ah,
                                    float bx, float by, float bw, float bh) {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
    }

    /**
     * Returns true if a point is inside an axis-aligned rectangle.
     *
     * @param px point x
     * @param py point y
     * @param rx rectangle left
     * @param ry rectangle top
     * @param rw rectangle width
     * @param rh rectangle height
     * @return true if the point is inside (or on the edge)
     */
    public static boolean containsPoint(float px, float py, float rx, float ry, float rw, float rh) {
        return px >= rx && px <= rx + rw && py >= ry && py <= ry + rh;
    }

    /**
     * Computes the Euclidean distance between two points.
     *
     * @param x1 first point x
     * @param y1 first point y
     * @param x2 second point x
     * @param y2 second point y
     * @return the Euclidean distance
     */
    public static float distance(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /**
     * Clamps a value to the given range.
     *
     * @param value the value to clamp
     * @param min   the minimum (inclusive)
     * @param max   the maximum (inclusive)
     * @return the clamped value
     */
    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}