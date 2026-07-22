package engine;

/**
 * A global screen-shake utility that accumulates a decaying random offset.
 * <p>
 * Call {@link #shake(float, float)} from any script to trigger a shake,
 * then read {@link #getOffsetX()} / {@link #getOffsetY()} in the render
 * pipeline to apply the offset.
 * </p>
 * 
 * <p>Usage in a script:
 * <pre>{@code
 * ScreenShake.shake(5.0f, 0.3f); // intensity=5, duration=0.3s
 * }</pre>
 * </p>
 * 
 * <p>Integration in the renderer (paintComponent):
 * <pre>{@code
 * g2.translate(ScreenShake.getOffsetX(), ScreenShake.getOffsetY());
 * }</pre>
 * </p>
 */
public final class ScreenShake {

    private static float remaining = 0f;
    private static float intensity = 0f;
    private static float offsetX = 0f;
    private static float offsetY = 0f;

    private ScreenShake() {}

    /**
     * Triggers a screen shake effect. Calling this while a shake is already
     * active will add to the remaining duration (the stronger intensity wins).
     *
     * @param shakeIntensity maximum pixel offset (e.g. 5.0f)
     * @param duration       duration in seconds (e.g. 0.3f)
     */
    public static void shake(float shakeIntensity, float duration) {
        // If a shake is already running, take the stronger intensity
        if (remaining > 0f && shakeIntensity < intensity) {
            // Keep the old, stronger intensity — just extend the duration
            remaining = Math.max(remaining, duration);
        } else {
            intensity = shakeIntensity;
            remaining = Math.max(remaining, duration);
        }
    }

    /**
     * Call once per frame with the frame delta (in seconds) to decay the shake.
     * Returns true while the shake is active.
     */
    public static boolean update(float deltaSec) {
        if (remaining <= 0f) {
            offsetX = 0f;
            offsetY = 0f;
            return false;
        }

        remaining -= deltaSec;
        if (remaining < 0f) remaining = 0f;

        // Random offset that decays as remaining approaches zero
        float t = remaining / Math.max(intensity, 0.001f);
        float falloff = Math.min(t, 1f);

        offsetX = (float) (Math.random() * 2f - 1f) * intensity * falloff;
        offsetY = (float) (Math.random() * 2f - 1f) * intensity * falloff;

        return remaining > 0f;
    }

    /** Returns the current X shake offset in pixels. */
    public static float getOffsetX() {
        return offsetX;
    }

    /** Returns the current Y shake offset in pixels. */
    public static float getOffsetY() {
        return offsetY;
    }

    /** Immediately stops any active shake. */
    public static void stop() {
        remaining = 0f;
        intensity = 0f;
        offsetX = 0f;
        offsetY = 0f;
    }

    /** Returns true if a shake is currently active. */
    public static boolean isShaking() {
        return remaining > 0f;
    }
}