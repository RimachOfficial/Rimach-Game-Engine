package components;

import engine.BoundingBox;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * A collider component that defines a rectangular boundary box for a GameObject.
 * 
 * <p>This component allows objects to detect when they overlap with other
 * colliders in the scene. The collider size is independent of any visual
 * representation, giving full control over the interaction area.</p>
 * 
 * <p>When attached to a GameObject, the collider's bounding box is derived
 * from the object's world position plus the configurable width and height.</p>
 */
public class UIColliderComponent implements ScriptObject {

    /** The width of the collider in world units. */
    public int width = 50;

    /** The height of the collider in world units. */
    public int height = 50;

    /** Horizontal offset relative to the parent GameObject's position. */
    public int offsetX = 0;

    /** Vertical offset relative to the parent GameObject's position. */
    public int offsetY = 0;

    /** Whether to draw the collider outline for debugging purposes. */
    public boolean showDebug = true;

    @Override
    public void Update(GameObject parent) {
        // Collision checks are typically performed externally via isOverlapping().
        // No per-frame update logic is needed here.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;

        BoundingBox box = getBoundingBox(parent);

        g2.setColor(new Color(0, 255, 0, 80));   // semi-transparent green fill
        g2.fillRect((int) box.x, (int) box.y, (int) box.width, (int) box.height);

        g2.setColor(new Color(0, 200, 0, 200));   // solid green border
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect((int) box.x, (int) box.y, (int) box.width, (int) box.height);
        g2.setStroke(new BasicStroke(1.0f));
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Returns the world-space bounding box of this collider based on the
     * parent GameObject's position and this collider's width and height.
     *
     * @param parent the GameObject this component is attached to
     * @return a BoundingBox representing the collider's area in world space
     */
    public BoundingBox getBoundingBox(GameObject parent) {
        if (parent == null) {
            return new BoundingBox(0, 0, width, height);
        }
        return new BoundingBox(
            parent.getGameObject_XPos() + offsetX,
            parent.getGameObject_YPos() + offsetY,
            width,
            height
        );
    }

    /**
     * Checks whether this collider's bounding box overlaps with the bounding
     * box of another GameObject's collider.
     *
     * <p>This is a convenience method that looks for a {@code UIColliderComponent}
     * on the other object. If the other object has no collider, no overlap is
     * possible and this returns false.</p>
     *
     * @param parent the GameObject this component is attached to
     * @param other  the other GameObject to test against
     * @return true if both objects have colliders and they overlap
     */
    public boolean isOverlapping(GameObject parent, GameObject other) {
        if (other == null) return false;

        UIColliderComponent otherCollider = other.GetComponent(UIColliderComponent.class);
        if (otherCollider == null) return false;

        BoundingBox myBox = getBoundingBox(parent);
        BoundingBox otherBox = otherCollider.getBoundingBox(other);

        return myBox.overlaps(otherBox);
    }

    /**
     * Checks whether this collider's bounding box contains a specific point
     * in world space.
     *
     * @param parent the GameObject this component is attached to
     * @param px     the x-coordinate of the point (world space)
     * @param py     the y-coordinate of the point (world space)
     * @return true if the point is inside this collider's bounding box
     */
    public boolean containsPoint(GameObject parent, float px, float py) {
        return getBoundingBox(parent).containsPoint(px, py);
    }
}