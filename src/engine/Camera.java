package engine;

import java.awt.Rectangle;

import engine.EngineContext;

/**
 * A managed camera that follows a target GameObject with smooth interpolation,
 * provides world-to-screen coordinate conversion, and view bounds clamping.
 * 
 * <p>Usage in GamePanel:
 * <pre>{@code
 * private Camera camera = new Camera(screenWidth, screenHeight);
 * 
 * // Per-frame:
 * camera.update(deltaSec);
 * 
 * // In paintComponent():
 * camera.applyTransform(g2);
 * // ... render all objects ...
 * camera.restoreTransform(g2);
 * }</pre>
 * </p>
 */
public class Camera {

    // ==========================================
    // CURRENT (active instance, set by GamePanel)
    // ==========================================

    /** The currently active Camera instance. Set by the owning GamePanel. */
    private static volatile Camera current;

    /**
     * Returns the currently active Camera, or null if none is set.
     */
    public static Camera getCurrent() {
        return current;
    }

    /**
     * Sets the currently active Camera instance.
     * Called by the owning GamePanel/GamePreviewWindow.
     */
    public static void setCurrent(Camera camera) {
        current = camera;
    }

    // ==========================================
    // POSITION & TARGET
    // ==========================================

    /** World position of the camera's top-left corner. */
    private float x, y;

    /** The position the camera is smoothly moving toward. */
    private float targetX, targetY;

    // ==========================================
    // FOLLOW TARGET
    // ==========================================

    /** The GameObject the camera should follow (optional). */
    private GameObject followTarget;

    /** Lerp factor for smooth follow (0 = no movement, 1 = instant snap). */
    private float smoothSpeed = 0.1f;

    // ==========================================
    // VIEWPORT
    // ==========================================

    private int viewportWidth;
    private int viewportHeight;

    // ==========================================
    // ZOOM
    // ==========================================

    private float zoom = 1.0f;

    // ==========================================
    // BOUNDS
    // ==========================================

    private boolean boundsEnabled = false;
    private float minX, minY, maxX, maxY;

    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    /**
     * Creates a camera with the specified viewport dimensions.
     *
     * @param viewportWidth  the width of the rendering area in pixels
     * @param viewportHeight the height of the rendering area in pixels
     */
    public Camera(int viewportWidth, int viewportHeight) {
        this.viewportWidth = viewportWidth;
        this.viewportHeight = viewportHeight;
    }

    // ==========================================
    // SET FOLLOW TARGET
    // ==========================================

    /**
     * Sets the GameObject that this camera will follow.
     * Pass {@code null} to stop following.
     *
     * @param target the GameObject to follow, or null
     */
    public void setFollowTarget(GameObject target) {
        this.followTarget = target;
    }

    // ==========================================
    // UPDATE (Smooth Follow + Clamp)
    // ==========================================

    /**
     * Updates the camera each frame. If a follow target is set, the camera
     * lerps toward it for smooth movement, then clamps to bounds if configured.
     * Reads delta time from {@link EngineContext#getDeltaSec()}.
     */
    public void update() {
        float deltaSec = EngineContext.getDeltaSec();

        // Compute desired position from follow target
        if (followTarget != null) {
            // Center the camera on the target
            float desiredX = followTarget.getGameObject_XPos() - viewportWidth / 2f;
            float desiredY = followTarget.getGameObject_YPos() - viewportHeight / 2f;

            targetX = desiredX;
            targetY = desiredY;
        }

        // Smooth interpolation toward target
        float t = 1.0f - (float) Math.pow(1.0f - smoothSpeed, deltaSec * 60.0f);
        x = MathUtils.lerp(x, targetX, t);
        y = MathUtils.lerp(y, targetY, t);

        // Clamp to bounds if enabled
        if (boundsEnabled) {
            clampToBounds();
        }
    }

    // ==========================================
    // COORDINATE CONVERSION
    // ==========================================

    /**
     * Converts a world-space x-coordinate to screen pixel x.
     */
    public int worldToScreenX(float worldX) {
        return Math.round((worldX - x) * zoom);
    }

    /**
     * Converts a world-space y-coordinate to screen pixel y.
     */
    public int worldToScreenY(float worldY) {
        return Math.round((worldY - y) * zoom);
    }

    /**
     * Converts a screen pixel x to world-space x.
     */
    public float screenToWorldX(int screenX) {
        return screenX / zoom + x;
    }

    /**
     * Converts a screen pixel y to world-space y.
     */
    public float screenToWorldY(int screenY) {
        return screenY / zoom + y;
    }

    // ==========================================
    // VIEW BOUNDS (for culling)
    // ==========================================

    /**
     * Returns the visible world rectangle for view culling.
     * Objects outside this rectangle can be skipped during rendering.
     *
     * @return a Rectangle in world-space coordinates of the visible area
     */
    public Rectangle getViewBounds() {
        return new Rectangle(
            Math.round(x),
            Math.round(y),
            Math.round(viewportWidth / zoom),
            Math.round(viewportHeight / zoom)
        );
    }

    // ==========================================
    // BOUNDS CLAMPING
    // ==========================================

    /**
     * Sets clamping bounds for the camera. The camera will not move outside
     * these world-space boundaries.
     *
     * @param minX minimum world x (top-left)
     * @param minY minimum world y (top-left)
     * @param maxX maximum world x (bottom-right)
     * @param maxY maximum world y (bottom-right)
     */
    public void setBounds(float minX, float minY, float maxX, float maxY) {
        this.minX = minX;
        this.minY = minY;
        this.maxX = maxX;
        this.maxY = maxY;
        this.boundsEnabled = true;
    }

    /**
     * Removes any previously set bounds, allowing free camera movement.
     */
    public void clearBounds() {
        this.boundsEnabled = false;
    }

    private void clampToBounds() {
        float viewWorldWidth = viewportWidth / zoom;
        float viewWorldHeight = viewportHeight / zoom;

        // Ensure the viewport doesn't exceed the world bounds
        float clampedMinX = minX;
        float clampedMaxX = maxX - viewWorldWidth;
        float clampedMinY = minY;
        float clampedMaxY = maxY - viewWorldHeight;

        // If the world is smaller than the viewport, center the camera
        if (viewWorldWidth > maxX - minX) {
            x = (minX + maxX - viewWorldWidth) / 2f;
        } else {
            x = MathUtils.clamp(x, clampedMinX, clampedMaxX);
        }

        if (viewWorldHeight > maxY - minY) {
            y = (minY + maxY - viewWorldHeight) / 2f;
        } else {
            y = MathUtils.clamp(y, clampedMinY, clampedMaxY);
        }

        // Also clamp the target so it doesn't drift outside bounds
        targetX = MathUtils.clamp(targetX, clampedMinX, clampedMaxX);
        targetY = MathUtils.clamp(targetY, clampedMinY, clampedMaxY);
    }

    // ==========================================
    // TRANSFORM HELPERS
    // ==========================================

    /**
     * Applies the camera transform to the graphics context.
     * Call this before rendering game objects.
     * <p>
     * This translates by {@code (-x, -y)} and applies zoom scaling
     * around the top-left corner.
     *
     * @param g2 the graphics context to transform
     */
    public void applyTransform(java.awt.Graphics2D g2) {
        g2.scale(zoom, zoom);
        g2.translate(-x, -y);
    }

    /**
     * Restores the camera transform from the graphics context.
     * Call this after rendering game objects.
     * <p>
     * Reverses the operations done by {@link #applyTransform(Graphics2D)}:
     * translates back by {@code (x, y)} and applies 1/zoom inverse scale.
     *
     * @param g2 the graphics context to restore
     */
    public void restoreTransform(java.awt.Graphics2D g2) {
        g2.translate(x, y);
        g2.scale(1.0 / zoom, 1.0 / zoom);
    }

    // ==========================================
    // GETTERS & SETTERS
    // ==========================================

    /**
     * Returns the camera's world x-position (top-left of view).
     */
    public float getX() {
        return x;
    }

    /**
     * Returns the camera's world y-position (top-left of view).
     */
    public float getY() {
        return y;
    }

    /**
     * Returns the current zoom level (1.0 = no zoom).
     */
    public float getZoom() {
        return zoom;
    }

    /**
     * Sets the zoom level.
     * <p>Values less than 1 zoom out; values greater than 1 zoom in.
     * A value of 1.0 is the default (no zoom).
     *
     * @param zoom the new zoom level (must be greater than 0)
     * @throws IllegalArgumentException if zoom is 0 or negative
     */
    public void setZoom(float zoom) {
        if (zoom <= 0f) {
            throw new IllegalArgumentException("Zoom must be greater than 0, got: " + zoom);
        }
        this.zoom = zoom;
    }

    /**
     * Returns the viewport width in pixels.
     */
    public int getViewportWidth() {
        return viewportWidth;
    }

    /**
     * Returns the viewport height in pixels.
     */
    public int getViewportHeight() {
        return viewportHeight;
    }

    /**
     * Sets the viewport dimensions.
     *
     * @param width  the new viewport width in pixels
     * @param height the new viewport height in pixels
     */
    public void setViewportSize(int width, int height) {
        this.viewportWidth = width;
        this.viewportHeight = height;
    }

    /**
     * Returns the smooth follow speed (lerp factor).
     * Lower values = slower, smoother camera movement.
     */
    public float getSmoothSpeed() {
        return smoothSpeed;
    }

    /**
     * Sets the smooth follow speed.
     * <p>
     * This is the lerp factor applied each frame. Lower values (e.g., 0.01f)
     * produce a slower, more gradual follow. Higher values (e.g., 0.5f) are
     * more responsive. A value of 1.0 makes the camera snap instantly.
     *
     * @param smoothSpeed the lerp factor in [0, 1]
     */
    public void setSmoothSpeed(float smoothSpeed) {
        this.smoothSpeed = MathUtils.clamp01(smoothSpeed);
    }

    /**
     * Returns the current follow target, or null if none is set.
     */
    public GameObject getFollowTarget() {
        return followTarget;
    }

    /**
     * Returns true if clamping bounds are enabled.
     */
    public boolean hasBounds() {
        return boundsEnabled;
    }
}