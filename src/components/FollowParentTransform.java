package components;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;

/**
 * A component that makes a GameObject follow its parent's position.
 * <p>
 * Attach this to any child GameObject to automatically position it relative to
 * its parent. The child's world position is set to {@code parent.position + offset}
 * each frame during {@link #LateUpdate(GameObject)}.
 * </p>
 * 
 * <p>This component is automatically attached when creating or moving a GameObject
 * under a parent. It can be manually removed if you want independent positioning.</p>
 * 
 * <p>The component automatically detects when a script manually moves the child
 * via {@code setGameObject_XPos/setGameObject_YPos} and recalculates its offset
 * to maintain the new relative position — no manual offset management needed.</p>
 * 
 * <p>Inspector fields:</p>
 * <ul>
 *   <li><b>offsetX</b> — horizontal offset from the parent's X position</li>
 *   <li><b>offsetY</b> — vertical offset from the parent's Y position</li>
 * </ul>
 */
public class FollowParentTransform implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    /** Horizontal offset from the parent's X position. */
    public int offsetX = 0;

    /** Vertical offset from the parent's Y position. */
    public int offsetY = 0;

    // ==========================================
    // ScriptObject IMPLEMENTATION
    // ==========================================

    /**
     * Runs after most scripts (default order = 0) so that movement scripts
     * update the parent's position first, then the child follows.
     */
    @Override
    public int getExecutionOrder() {
        return 100;
    }

    @Override
    public void LateUpdate(GameObject parent) {
        GameObject par = parent.getParent();
        if (par == null) return;

        // If the child was manually moved (by a script), recalculate the offset
        // so it stays at its new position relative to the parent.
        if (parent.isPositionChanged()) {
            recalculateOffset(parent);
            parent.clearPositionChanged();
        }

        parent.setGameObject_XPos(par.getGameObject_XPos() + offsetX);
        parent.setGameObject_YPos(par.getGameObject_YPos() + offsetY);

        // Clear the positionChanged flag AFTER setting position, so that
        // setGameObject_XPos/YPos doesn't re-trigger it and cause
        // recalculateOffset to corrupt the offset on the next frame.
        parent.clearPositionChanged();
    }

    @Override
    public void Update(GameObject parent) {
        // Update is used for initial sync and when the game loop isn't running
        // (editor mode). In editor mode, LateUpdate may not be called in a loop,
        // so we sync here too.
        GameObject par = parent.getParent();
        if (par == null) return;

        // Same auto-recalculation logic for editor mode
        if (parent.isPositionChanged()) {
            recalculateOffset(parent);
            parent.clearPositionChanged();
        }

        parent.setGameObject_XPos(par.getGameObject_XPos() + offsetX);
        parent.setGameObject_YPos(par.getGameObject_YPos() + offsetY);

        // Clear the positionChanged flag AFTER setting position, so that
        // setGameObject_XPos/YPos doesn't re-trigger it.
        parent.clearPositionChanged();
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Recalculates the offset so the child maintains its current world position
     * relative to the parent. Call this after manually moving the child.
     *
     * @param child the GameObject this component is attached to
     */
    public void recalculateOffset(GameObject child) {
        GameObject par = child.getParent();
        if (par == null) {
            offsetX = 0;
            offsetY = 0;
            return;
        }
        offsetX = child.getGameObject_XPos() - par.getGameObject_XPos();
        offsetY = child.getGameObject_YPos() - par.getGameObject_YPos();
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No custom rendering needed
    }

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Not needed
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Not needed
    }
}