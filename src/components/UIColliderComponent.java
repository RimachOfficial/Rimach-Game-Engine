package components;

import engine.EngineContext;
import engine.GameObject;
import engine.math.BoundingBox;
import engine.ScriptObject;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Defines a rectangular collision bounding box for a GameObject.
 * <p>
 * Registers itself with the engine-wide {@link engine.CollisionSystem} each frame.
 * All collision resolution (entity-entity, tilemap) flows through CollisionSystem.
 * Scripts should NOT do collision math directly — use
 * {@code Main.getCollisionSystem().moveAndCollide()} and
 * {@code Main.getCollisionSystem().getOverlapping()}.
 * </p>
 *
 * <p>Inspector fields:</p>
 * <ul>
 *   <li>{@code width}, {@code height} — size of the collider bounding box</li>
 *   <li>{@code offsetX}, {@code offsetY} — offset relative to the parent's position</li>
 *   <li>{@code showDebug} — whether to draw the collider outline in green</li>
 * </ul>
 */
public class UIColliderComponent implements ScriptObject, engine.net.ServerReplicated {

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Width of the collider in world units. */
    public int width = 50;

    /** Height of the collider in world units. */
    public int height = 50;

    /** Horizontal offset relative to the parent GameObject's position. */
    public int offsetX = 0;

    /** Vertical offset relative to the parent GameObject's position. */
    public int offsetY = 0;

    /** Whether to draw the collider outline for debugging. */
    public boolean showDebug = true;

    /** If true, this collider acts as a trigger (detectable via getOverlapping
     *  but does not block movement in moveAndCollide). */
    public boolean isTrigger = false;

    /** If true, this collider participates in dynamic light shadow extrusion. */
    public boolean shouldApplyForShadows = true;

    // ==========================================
    // RUNTIME STATE
    // ==========================================

    /** Cached reference to the engine-wide collision system. */
    private transient engine.CollisionSystem collisionSystem = null;

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void EarlyUpdate(GameObject parent) {
        if (collisionSystem == null) {
            collisionSystem = EngineContext.getCollisionSystem();
        }
        if (collisionSystem != null) {
            collisionSystem.registerCollider(parent, getBoundingBox(parent), isTrigger);
        }
    }

    @Override
    public void Update(GameObject parent) {
        // All collision resolution is now handled by engine.CollisionSystem
        // via moveAndCollide() and getOverlapping().
        // This component only defines the bounding box and registers it.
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
    // PUBLIC API — Bounding Box
    // ==========================================

    /**
     * Returns the world-space bounding box of this collider.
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

    // ==========================================
    // DEPRECATED — Use CollisionSystem directly
    // ==========================================

    /**
     * @deprecated Use {@code Main.getCollisionSystem().getOverlapping(parent)} instead.
     */
    @Deprecated
    public boolean isOverlapping(GameObject parent, GameObject other) {
        if (other == null) return false;
        UIColliderComponent otherCollider = other.GetComponent(UIColliderComponent.class);
        if (otherCollider == null) return false;
        return getBoundingBox(parent).overlaps(otherCollider.getBoundingBox(other));
    }

    /**
     * @deprecated Use {@code Main.getCollisionSystem().isPointOverlapping()} instead.
     */
    @Deprecated
    public boolean containsPoint(GameObject parent, float px, float py) {
        return getBoundingBox(parent).containsPoint(px, py);
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 0; }
}