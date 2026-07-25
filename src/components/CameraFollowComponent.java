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

    // ==========================================
    // INTERNAL STATE
    // ==========================================

    private transient boolean hasSnapped = false;

    /** Cached original camera speed before snap override. */
    private transient float originalCameraSpeed = -1f;

    // Use a higher execution order so this runs after movement scripts (default order = 0)
    @Override
    public int getExecutionOrder() {
        return 100;
    }

    @Override
    public void Update(GameObject parent) {
        Camera cam = Camera.getCurrent();
        if (cam == null) return;

        // Store original camera speed once so we can restore later
        if (originalCameraSpeed < 0f) {
            originalCameraSpeed = cam.getSmoothSpeed();
        }

        // Bind the camera's follow target to this GameObject
        cam.setFollowTarget(parent);

        // Snapping on start — teleport the camera to the target instantly
        if (snapOnStart && !hasSnapped) {
            hasSnapped = true;
            cam.setSmoothSpeed(1.0f);
        } else {
            // Restore configured or original speed on subsequent frames
            if (smoothSpeed > 0f) {
                cam.setSmoothSpeed(smoothSpeed);
            } else if (originalCameraSpeed > 0f) {
                cam.setSmoothSpeed(originalCameraSpeed);
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No rendering needed
    }
}