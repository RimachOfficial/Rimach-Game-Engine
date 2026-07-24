package components;

import engine.BoundingBox;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;
import main.ConsolePanel;
import main.Main;

/**
 * A combined collider and tilemap collision component.
 * <p>
 * Handles:
 * <ul>
 *   <li>Defining a rectangular bounding box for a GameObject (debug draw, overlap queries)</li>
 *   <li>Automatic tilemap collision — finds any {@link TilemapComponent} in the scene
 *       (no name string needed) and prevents the parent from walking through blocked tiles</li>
 * </ul>
 * </p>
 *
 * <h3>Collider fields (inspector)</h3>
 * <ul>
 *   <li>{@code width}, {@code height} — size of the collider bounding box</li>
 *   <li>{@code offsetX}, {@code offsetY} — offset relative to the parent's position</li>
 *   <li>{@code showDebug} — whether to draw the collider outline in green</li>
 * </ul>
 *
 * <h3>Tilemap collision fields (inspector)</h3>
 * <ul>
 *   <li>{@code enableTileCollision} — when true, the component auto-detects the first
 *       {@link TilemapComponent} in the scene and prevents walking through blocked tiles</li>
 *   <li>{@code checkCorners} — when true (default), all four corners of the bounding box
 *       are tested. When false, only the top-left corner is tested (faster, less accurate)</li>
 * </ul>
 *
 * <p>Execution order is {@code +10}, which runs after typical movement scripts
 * (like {@code PlayerController} at {@code -8}). This ensures movement scripts move
 * the object first, then this component corrects overlaps into blocked tiles.</p>
 */
public class UIColliderComponent implements ScriptObject {

    // ==========================================
    // INSPECTOR FIELDS — Collider
    // ==========================================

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

    // ==========================================
    // INSPECTOR FIELDS — Tilemap Collision
    // ==========================================

    /** When true, the component will prevent walking through blocked tiles on the tilemap. */
    public boolean enableTileCollision = false;

    /**
     * When true, checks all four corners of the collider box.
     * When false, only checks the top-left corner.
     */
    public boolean checkCorners = true;

    // ==========================================
    // RUNTIME STATE
    // ==========================================

    /** Resolved reference to the tilemap's collision query helper. */
    private transient TilemapComponent tilemap = null;

    /** Parent's position saved at the start of the frame (before movement scripts run). */
    private transient int prevX, prevY;

    /** Whether tilemap init has been attempted. */
    private transient boolean tilemapInitAttempted = false;

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Always save position for entity collision resolution
        prevX = parent.getGameObject_XPos();
        prevY = parent.getGameObject_YPos();

        if (enableTileCollision) {
            if (!tilemapInitAttempted) {
                findTilemap();
                tilemapInitAttempted = true;
            }
        }
    }

    @Override
    public void Update(GameObject parent) {
        int currX = parent.getGameObject_XPos();
        int currY = parent.getGameObject_YPos();

        // ================================================================
        // STEP 1: Tilemap collision resolution (per-axis slide)
        // ================================================================
        if (enableTileCollision && tilemap != null) {
            // Test X movement independently (with Y held at prevY)
            parent.setGameObject_YPos(prevY);
            parent.setGameObject_XPos(currX);
            if (isOnBlockedTile(parent)) {
                parent.setGameObject_XPos(prevX); // revert only X
            }

            // Test Y movement independently (with resolved X)
            int resolvedX = parent.getGameObject_XPos();
            parent.setGameObject_YPos(currY);
            parent.setGameObject_XPos(resolvedX);
            if (isOnBlockedTile(parent)) {
                parent.setGameObject_YPos(prevY); // revert only Y
            }
        }

        // ================================================================
        // STEP 2: Entity-entity collision resolution (per-axis slide)
        // Prevents this object from overlapping other colliders in the scene
        // (e.g. enemies clipping into the player or into each other).
        // ================================================================
        resolveEntityCollision(parent);
    }

    /**
     * Per-axis entity-entity collision resolution.
     * Tests X movement with Y held at the frame-start position, then tests Y
     * movement with the resolved X. This allows sliding along other entities
     * just like sliding along tilemap walls.
     */
    private void resolveEntityCollision(GameObject parent) {
        if (Main.activeScene == null) return;

        List<GameObject> allObjects = Main.activeScene.getAllGameObjectsFlat();
        if (allObjects == null || allObjects.isEmpty()) return;

        int currX = parent.getGameObject_XPos();
        int currY = parent.getGameObject_YPos();

        // --- Test X with Y held at frame-start ---
        parent.setGameObject_YPos(prevY);
        parent.setGameObject_XPos(currX);
        if (isOverlappingAny(parent, allObjects)) {
            parent.setGameObject_XPos(prevX); // revert only X
        }

        // --- Test Y with resolved X ---
        int resolvedX = parent.getGameObject_XPos();
        parent.setGameObject_YPos(currY);
        parent.setGameObject_XPos(resolvedX);
        if (isOverlappingAny(parent, allObjects)) {
            parent.setGameObject_YPos(prevY); // revert only Y
        }
    }

    /**
     * Returns true if the parent's collider overlaps any other collider
     * in the given list (excluding itself).
     */
    private boolean isOverlappingAny(GameObject parent, List<GameObject> others) {
        for (GameObject other : others) {
            if (other == parent) continue;
            if (isOverlapping(parent, other)) return true;
        }
        return false;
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
    // TILEMAP COLLISION CHECK
    // ==========================================

    /**
     * Returns {@code true} if any part of this object's collider bounding box
     * overlaps a blocked tile on the tilemap.
     * <p>
     * Points that fall outside the tilemap bounds are treated as passable
     * (not blocked), so the player can move freely outside the tilemap area.
     * </p>
     */
    private boolean isOnBlockedTile(GameObject parent) {
        BoundingBox box = getBoundingBox(parent);

        if (checkCorners) {
            // Check all four corners of the bounding box
            float x1 = box.x;
            float y1 = box.y;
            float x2 = box.x + box.width - 1;
            float y2 = box.y + box.height - 1;

            return isWithinBounds(x1, y1) && tilemap.isBlocked(x1, y1)        // top-left
                || isWithinBounds(x2, y1) && tilemap.isBlocked(x2, y1)        // top-right
                || isWithinBounds(x1, y2) && tilemap.isBlocked(x1, y2)        // bottom-left
                || isWithinBounds(x2, y2) && tilemap.isBlocked(x2, y2);       // bottom-right
        } else {
            // Single-point check (top-left corner only) — faster but may let
            // the player clip into walls from the side.
            return isWithinBounds(box.x, box.y) && tilemap.isBlocked(box.x, box.y);
        }
    }

    /**
     * Returns {@code true} if the given world-space pixel position falls
     * within the tilemap's bounds. Positions outside the map are treated
     * as passable to prevent the player from getting stuck.
     * <p>
     * Uses {@link TilemapComponent#pixelToTileX} and
     * {@link TilemapComponent#pixelToTileY} which return {@code -1} for
     * out-of-bounds coordinates, making this check straightforward.
     * </p>
     */
    private boolean isWithinBounds(float pixelX, float pixelY) {
        if (tilemap == null) return false;
        int col = tilemap.pixelToTileX(pixelX);
        int row = tilemap.pixelToTileY(pixelY);
        return col >= 0 && row >= 0;
    }

    /**
     * Scans all root GameObjects in the active scene for a TilemapComponent.
     * <p>
     * Unlike the old approach, this does not require a {@code tilemapObjectName}
     * field — it finds the tilemap automatically. The first {@link TilemapComponent}
     * found wins (there is usually only one).
     * </p>
     */
    private void findTilemap() {
        if (Main.activeScene == null) return;

        List<GameObject> allObjects = Main.activeScene.GetGameObjects();
        for (GameObject obj : allObjects) {
            TilemapComponent tm = obj.GetComponent(TilemapComponent.class);
            if (tm != null) {
                this.tilemap = tm;
                ConsolePanel.writeLine("UIColliderComponent: Found TilemapComponent on '"
                    + obj.Get_GameObjectName() + "' — tile collision active.");
                return;
            }
            // Also check children
            TilemapComponent childTm = findTilemapInChildren(obj);
            if (childTm != null) {
                this.tilemap = childTm;
                ConsolePanel.writeLine("UIColliderComponent: Found TilemapComponent on '"
                    + obj.Get_GameObjectName() + "' (child) — tile collision active.");
                return;
            }
        }

        ConsolePanel.writeLine("UIColliderComponent: No TilemapComponent found in the scene. "
            + "Tile collision is disabled.");
    }

    /**
     * Recursively searches for a TilemapComponent in the children of the given GameObject.
     */
    private TilemapComponent findTilemapInChildren(GameObject obj) {
        for (GameObject child : obj.getChildren()) {
            TilemapComponent tm = child.GetComponent(TilemapComponent.class);
            if (tm != null) return tm;
            TilemapComponent nested = findTilemapInChildren(child);
            if (nested != null) return nested;
        }
        return null;
    }

    // ==========================================
    // PUBLIC API — Collider Queries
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

    // ==========================================
    // ScriptObject LIFE CYCLE
    // ==========================================

    /**
     * Execution order = +10, which is later than movement scripts like
     * PlayerController (-8) and CoinCollector (-10). This ensures that
     * movement scripts move the object first, and then this component
     * corrects any overlap into blocked tiles.
     */
    @Override
    public int getExecutionOrder() { return 10; }

    @Override
    public int getRenderOrder() { return 0; }
}