package engine.net;

/**
 * Server-side check for client-reported positions.
 */
public final class MovementValidator {

    private MovementValidator() {}

    /**
     * Returns where an object may move this step: the requested position when it
     * is within {@code maxDistance} of the current one, otherwise the point
     * {@code maxDistance} along the same direction. Non-finite coordinates are
     * ignored and the current position is returned.
     *
     * @param fromX       current x
     * @param fromY       current y
     * @param toX         requested x
     * @param toY         requested y
     * @param maxDistance largest allowed move in this step (pixels)
     * @return {x, y} of the accepted position
     */
    public static float[] clampStep(float fromX, float fromY, float toX, float toY, float maxDistance) {
        if (!Float.isFinite(toX) || !Float.isFinite(toY)) {
            return new float[] { fromX, fromY };
        }
        float dx = toX - fromX;
        float dy = toY - fromY;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        if (dist <= maxDistance || dist == 0f) {
            return new float[] { toX, toY };
        }
        float scale = Math.max(0f, maxDistance) / dist;
        return new float[] { fromX + dx * scale, fromY + dy * scale };
    }
}
