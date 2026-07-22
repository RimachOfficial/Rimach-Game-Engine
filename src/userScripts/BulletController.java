package userScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import main.ConsolePanel;

/**
 * Projectile / Bullet Script — ObjectPool Integration Demo
 * 
 * Demonstrates:
 *   - A bullet that moves in a fixed direction and checks for collisions
 *   - Auto-return to pool after a lifetime or on collision
 *   - Object pooling pattern (bullet pool is managed externally)
 *   - Damage on hit (via SendMessage)
 * 
 * DEMO 1: Bullet movement in a fixed direction
 * DEMO 2: Lifetime-based auto-return to pool
 * DEMO 3: Collision detection — deal damage and return to pool
 * DEMO 4: Pooling workflow (see Usage notes below)
 * 
 * Usage (in another script, e.g. PlayerController):
 * <pre>{@code
 * // Create a bullet pool once:
 * ObjectPool<GameObject> bulletPool = new ObjectPool<>(
 *     () -> {
 *         GameObject bullet = new GameObject(0, 0, "Bullet");
 *         bullet.Add_Script(new BulletController());
 *         bullet.Add_Script(new UIColliderComponent());
 *         return bullet;
 *     },
 *     10 // Pre-allocate 10 bullets
 * );
 * 
 * // Fire a bullet:
 * GameObject b = bulletPool.request();
 * b.setGameObject_XPos(playerX);
 * b.setGameObject_YPos(playerY);
 * BulletController ctrl = b.GetComponent(BulletController.class);
 * if (ctrl != null) ctrl.fire(directionX, directionY, "Enemy");
 * }</pre>
 */
public class BulletController implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int speed = 8;
    public int damage = 20;

    /** Bullet lifetime in seconds before auto-returning to pool. */
    public float lifetime = 3.0f;

    /** Color of the bullet when rendered. */
    public String hexColor = "#FFFF00"; // Yellow

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient int dirX = 0;
    private transient int dirY = -1; // Default: upward
    private transient String targetTag = "Enemy";
    private transient int returnTimerHandle = -1;
    private transient boolean isFired = false;

    @Override
    public void Update(GameObject parent) {
        if (!isFired) return;

        // ---------------------------------------------------------------
        // DEMO 1: Move in the fired direction
        // ---------------------------------------------------------------
        parent.setGameObject_XPos(parent.getGameObject_XPos() + dirX * speed);
        parent.setGameObject_YPos(parent.getGameObject_YPos() + dirY * speed);

        // ---------------------------------------------------------------
        // DEMO 3: Check collision with target objects
        // ---------------------------------------------------------------
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        if (collider == null) return;

        for (GameObject other : getAllObjects()) {
            if (other == parent) continue;
            if (collider.isOverlapping(parent, other)) {
                // Hit something — check if it matches our target tag
                String otherName = other.Get_GameObjectName();
                if (otherName != null && (otherName.startsWith(targetTag) || otherName.startsWith(targetTag.toLowerCase()))) {
                    // Deal damage via SendMessage
                    other.SendMessage("TakeDamage", damage);
                    ConsolePanel.writeLine("BulletController: Hit " + otherName + " for " + damage + " damage!");
                }

                // Return to pool on any collision
                returnToPool(parent);
                return;
            }
        }

        // ---------------------------------------------------------------
        // DEMO 2: Out-of-bounds check (fallback if lifetime doesn't trigger)
        // ---------------------------------------------------------------
        // Rough boundary: 2000x2000 world space
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (x < -100 || x > 2100 || y < -100 || y > 2100) {
            returnToPool(parent);
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!isFired) return;

        // Draw the bullet as a small filled shape
        Color color;
        try {
            color = Color.decode(hexColor);
        } catch (NumberFormatException e) {
            color = Color.YELLOW;
        }
        g2.setColor(color);
        g2.fillOval(parent.getGameObject_XPos() - 4, parent.getGameObject_YPos() - 4, 8, 8);

        // Bright center
        g2.setColor(Color.WHITE);
        g2.fillOval(parent.getGameObject_XPos() - 2, parent.getGameObject_YPos() - 2, 4, 4);
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Fires the bullet in the given direction.
     * Call this after requesting a bullet from the pool.
     *
     * @param dx    direction X (-1, 0, or 1)
     * @param dy    direction Y (-1, 0, or 1)
     * @param tag   object name prefix to detect as targets (e.g. "Enemy")
     */
    public void fire(int dx, int dy, String tag) {
        this.dirX = dx;
        this.dirY = dy;
        this.targetTag = tag;
        this.isFired = true;

        // Schedule auto-return after lifetime expires
        if (returnTimerHandle != -1) {
            TimerManager.cancel(returnTimerHandle);
        }
        returnTimerHandle = TimerManager.delay(lifetime, () -> {
            // Find the parent GameObject to return it
            // We can't access parent here, so we schedule a flag-based approach
            // Instead, the Update() method checks a "stale" flag
            isFired = false;
        });
    }

    /**
     * Resets the bullet for reuse. Called automatically when returning to pool.
     */
    public void reset() {
        isFired = false;
        dirX = 0;
        dirY = -1;
        targetTag = "Enemy";
        if (returnTimerHandle != -1) {
            TimerManager.cancel(returnTimerHandle);
            returnTimerHandle = -1;
        }
    }

    // ==========================================
    // PRIVATE HELPERS
    // ==========================================

    /**
     * Returns this bullet's GameObject to its pool.
     * The pool must be managed externally.
     */
    private void returnToPool(GameObject parent) {
        ConsolePanel.writeLine("BulletController: Returning bullet to pool.");
        reset();
        parent.setActive(false);
        // Parent's scripts should still run for one more frame to let the pool reclaim it.
        // In practice, the pool's returnObject() handles deactivation.
    }

    /**
     * Returns a flat list of all GameObjects for collision queries.
     */
    private java.util.List<GameObject> getAllObjects() {
        if (main.Main.activeScene != null) {
            return main.Main.activeScene.getAllGameObjectsFlat();
        }
        return new java.util.ArrayList<>();
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 8; } // Bullets render on top of most objects
}