package userScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import engine.EngineContext;
import main.ConsolePanel;

/**
 * Projectile / Bullet Script — ObjectPool Integration Demo
 * 
 * Demonstrates:
 *   - Bullet movement using engine CollisionSystem.moveAndCollide()
 *   - Hit detection via CollisionSystem.getOverlapping()
 *   - Auto-return to pool after lifetime or collision
 */
public class BulletController implements ScriptObject {

    /** Log hits to the console. */
    public boolean showDebug = true;

    /** Bullets further than this from where they were fired go back to the pool. */
    public int maxDistance = 1200;

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int speed = 8;
    public int damage = 20;
    public float lifetime = 3.0f;
    public String hexColor = "#FFFF00";

    /** M11 — gunfire noise radius. Enemies within this aggro on the shot. */
    public float alertRadius = 320f;

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient int dirX = 0;
    private transient int dirY = -1;
    private transient String targetTag = "Enemy";
    private transient int returnTimerHandle = -1;
    private transient boolean isFired = false;
    private transient GameObject shooter;
    private transient java.util.function.Consumer<GameObject> onReturn;
    private transient int startX, startY;
    private transient GameObject self;
    private transient boolean launched = false;
    private transient boolean expired = false;

    @Override
    public void FixedUpdate(GameObject parent) {
        self = parent;
        if (!isFired) {
            if (expired) {   // lifetime ran out: back to the pool
                expired = false;
                returnToPool(parent);
            }
            return;
        }
        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (!launched) {
            launched = true;
            startX = parent.getGameObject_XPos();
            startY = parent.getGameObject_YPos();
            if (cs != null) {
                // Woken from the pool this frame: join the collision system now, and
                // hit whatever the muzzle is already inside (a zombie at point-blank)
                UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
                if (collider != null) cs.registerCollider(parent, collider.getBoundingBox(parent), collider.isTrigger);
                if (hitOverlapping(parent, cs)) return;
            }
        }

        // Move with collision resolution via the engine
        if (cs != null) {
            boolean blocked = cs.moveAndCollide(parent, dirX * speed, dirY * speed);
            if (hitOverlapping(parent, cs)) return;
            if (blocked) {   // hit a wall
                returnToPool(parent);
                return;
            }
        } else {
            // Fallback: move directly
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dirX * speed);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dirY * speed);
        }

        // Too far from where it was fired
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (Math.abs(x - startX) > maxDistance || Math.abs(y - startY) > maxDistance) {
            returnToPool(parent);
        }
    }

    /** Damages a target the bullet overlaps; anything it overlaps sends it back to the pool. */
    private boolean hitOverlapping(GameObject parent, engine.CollisionSystem cs) {
        for (GameObject other : cs.getOverlapping(parent)) {
            if (other == parent || other == shooter) continue;
            if (other.GetComponent(BulletController.class) != null) continue;   // bullets pass each other
            String otherName = other.Get_GameObjectName();
            if (otherName != null && (otherName.startsWith(targetTag) || otherName.startsWith(targetTag.toLowerCase()))) {
                other.SendMessage("TakeDamage", damage);
                if (showDebug) ConsolePanel.writeLine("BulletController: Hit " + otherName + " for " + damage + " damage!");
            }
            returnToPool(parent);
            return true;
        }
        return false;
    }

    @Override
    public void Update(GameObject parent) {
        // Collision and physics are handled in FixedUpdate
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!isFired) return;

        Color color;
        try {
            color = Color.decode(hexColor);
        } catch (NumberFormatException e) {
            color = Color.YELLOW;
        }
        g2.setColor(color);
        g2.fillOval(parent.getGameObject_XPos() - 4, parent.getGameObject_YPos() - 4, 8, 8);

        g2.setColor(Color.WHITE);
        g2.fillOval(parent.getGameObject_XPos() - 2, parent.getGameObject_YPos() - 2, 4, 4);
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    public void fire(int dx, int dy, String tag) {
        fire(dx, dy, tag, null, null);
    }

    /**
     * Fires the bullet from where it stands.
     *
     * @param dx       direction x (-1, 0, 1)
     * @param dy       direction y (-1, 0, 1)
     * @param tag      name prefix of what it damages
     * @param shooter  the object that fired it (never hit), or null
     * @param onReturn told when the bullet is done (hit something, flew too far
     *                 or its lifetime ran out), so a pool can take it back; null
     *                 to just switch it off
     */
    public void fire(int dx, int dy, String tag, GameObject shooter,
                     java.util.function.Consumer<GameObject> onReturn) {
        this.shooter = shooter;
        this.onReturn = onReturn;
        this.dirX = dx;
        this.dirY = dy;
        this.targetTag = tag;
        this.isFired = true;
        alertNearbyEnemies(shooter);   // M11 — gunfire attracts zombies

        if (returnTimerHandle != -1) {
            TimerManager.cancel(returnTimerHandle);
        }
        launched = false;
        expired = false;
        returnTimerHandle = TimerManager.delay(lifetime, () -> {
            isFired = false;
            expired = true;
        });
    }

    /** M11 — gunfire noise: alert every EnemyAI within alertRadius of the shot. */
    private void alertNearbyEnemies(GameObject shooter) {
        boolean server = engine.EngineContext.getServerNetwork() != null
                || engine.EngineContext.getClientNetwork() == null;
        if (!server) return;
        GameObject p = shooter != null ? shooter : GameObject.Find("Player");
        if (p == null) return;
        EnemyAI.alertNoise(p.getGameObject_XPos(), p.getGameObject_YPos(), alertRadius);
    }

    public void reset() {
        isFired = false;
        launched = false;
        expired = false;
        dirX = 0;
        dirY = -1;
        targetTag = "Enemy";
        if (returnTimerHandle != -1) {
            TimerManager.cancel(returnTimerHandle);
            returnTimerHandle = -1;
        }
    }

    private void returnToPool(GameObject parent) {
        java.util.function.Consumer<GameObject> back = onReturn;
        reset();
        shooter = null;
        onReturn = null;
        if (back != null) {
            back.accept(parent);
        } else {
            parent.setActive(false);
        }
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 8; }
}