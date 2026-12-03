package components;

import engine.Camera;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;

/**
 * A component that attaches a Camera to a GameObject.
 * <p>
 * Add this to any GameObject to make the active camera follow it.
 * Uses {@link Camera#getCurrent()} to find the active camera,
 * and {@link Camera#setFollowTarget(GameObject)} to bind the follow.
 * </p>
 * 
 * <p>This component has a higher {@link #getExecutionOrder()} so it runs
 * after movement scripts in LateUpdate, ensuring the camera follows
 * the object's latest position each frame.</p>
 * 
 * <p>Inspector fields:</p>
 * <ul>
 *   <li><b>followX</b>, <b>followY</b> — whether to follow on each axis (default both true)</li>
 *   <li><b>offsetX</b>, <b>offsetY</b> — additional world-space offset from the target's position</li>
 *   <li><b>snapOnStart</b> — if true, instantly snaps the camera to the target on scene load</li>
 *   <li><b>smoothSpeed</b> — overrides the camera's smooth speed while following this target</li>
 *   <li><b>zoom</b> — overrides the camera's zoom level while following this target (0 = use camera default)</li>
 * </ul>
 */
public class CameraFollowComponent implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    /** Whether to follow on the X axis. */
    public boolean followX = true;

    /** Whether to follow on the Y axis. */
    public boolean followY = true;

    /** Additional world-space offset from the target's position. */
    public float offsetX = 0f;

    /** Additional world-space offset from the target's position. */
    public float offsetY = 0f;

    /** If true, instantly snap the camera to the target on first update. */
    public boolean snapOnStart = true;

    /** 
     * Overrides the camera's smooth speed while following this target.
     * Set to 0 to use the camera's default smoothSpeed.
     */
    public float smoothSpeed = 0f;

    /**
     * Overrides the camera's zoom level while following this target.
     * Set to 0 to use the camera's default zoom (usually 1.0).
     */
    public float zoom = 0f;

    /**
     * Keeps the camera inside this rectangle of the world (usually the level's
     * size). 0 width or height = no limit.
     */
    public int boundsX = 0;
    public int boundsY = 0;
    public int boundsWidth = 0;
    public int boundsHeight = 0;

    // ==========================================
    // INTERNAL STATE
    // ==========================================

    private transient boolean hasSnapped = false;

    /** Cached original camera speed before snap override. */
    private transient float originalCameraSpeed = -1f;

    /** The base zoom to restore when zoom override is 0. Hardcoded to 1.0f (the engine's default). */
    private static final float BASE_ZOOM = 1.0f;

    // Use a higher execution order so this runs after movement scripts (default order = 0)
    @Override
    public int getExecutionOrder() {
        return 100;
    }

    @Override
    public void Update(GameObject parent) {
        Camera cam = Camera.getCurrent();
        if (cam == null) return;

        // Cache original camera speed once for later restore
        if (originalCameraSpeed < 0f) {
            originalCameraSpeed = cam.getSmoothSpeed();
        }

        // Bind the camera's follow target to this GameObject
        cam.setFollowTarget(parent);

        // Keep the view inside the level
        if (boundsWidth > 0 && boundsHeight > 0) {
            cam.setBounds(boundsX, boundsY, boundsX + boundsWidth, boundsY + boundsHeight);
        }

        // Snapping on start — teleport the camera to the target instantly
        if (snapOnStart && !hasSnapped) {
            hasSnapped = true;
            cam.setSmoothSpeed(1.0f);
            if (zoom > 0f) {
                cam.setZoom(zoom);
            }
        } else {
            // Restore configured or original speed on subsequent frames
            if (smoothSpeed > 0f) {
                cam.setSmoothSpeed(smoothSpeed);
            } else if (originalCameraSpeed > 0f) {
                cam.setSmoothSpeed(originalCameraSpeed);
            }
            // Apply zoom override if set, otherwise restore the engine default.
            // Always restore to a hardcoded 1.0f — never capture dynamically from
            // the camera, because that value could be influenced by other scripts
            // that ran earlier in the frame (order 0 vs our order 100).
            if (zoom > 0f) {
                cam.setZoom(zoom);
            } else {
                cam.setZoom(BASE_ZOOM);
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No rendering needed
    }
}