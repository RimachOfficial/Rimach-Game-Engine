package engine.collision;

import engine.GameObject;
import engine.math.BoundingBox;

/**
 * Internal collision entry representing a registered GameObject
 * with its world-space bounding box and collision flags.
 * <p>
 * Extracted from {@link engine.CollisionSystem}'s private inner Entry class.
 * </p>
 */
public final class ColliderEntry {

    public final GameObject obj;
    public final BoundingBox box;

    /** Offset between the object's raw position and the bounding box top-left. */
    public final float offsetX;
    public final float offsetY;

    public final boolean isTrigger;

    public ColliderEntry(GameObject obj, BoundingBox box, boolean isTrigger) {
        this.obj = obj;
        this.box = box;
        this.isTrigger = isTrigger;
        // Derive offset from the difference between the pre-adjusted box and the object position
        this.offsetX = box.x - obj.getGameObject_XPos();
        this.offsetY = box.y - obj.getGameObject_YPos();
    }
}
