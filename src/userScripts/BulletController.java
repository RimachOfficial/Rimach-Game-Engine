package userScripts;

import engine.GameObject;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;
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

    @Override
    public void FixedUpdate(GameObject parent) {
        if (!isFired) return;

        // Move with collision resolution via the engine
        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(parent, dirX * speed, dirY * speed);

            // Check for overlapping targets
            List<GameObject> overlapping = cs.getOverlapping(parent);
            for (GameObject other : overlapping) {
                if (other == parent) continue;
                String otherName = other.Get_GameObjectName();
                if (otherName != null && (otherName.startsWith(targetTag) || otherName.startsWith(targetTag.toLowerCase()))) {
                    other.SendMessage("TakeDamage", damage);
                    ConsolePanel.writeLine("BulletController: Hit " + otherName + " for " + damage + " damage!");
                }
                returnToPool(parent);
                return;
            }
        } else {
            // Fallback: move directly
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dirX * speed);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dirY * speed);
        }

        // Out-of-bounds check
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        if (x < -100 || x > 2100 || y < -100 || y > 2100) {
            returnToPool(parent);
        }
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
        this.dirX = dx;
        this.dirY = dy;
        this.targetTag = tag;
        this.isFired = true;
        alertNearbyEnemies();   // M11 — gunfire attracts zombies

        if (returnTimerHandle != -1) {
            TimerManager.cancel(returnTimerHandle);
        }
        returnTimerHandle = TimerManager.delay(lifetime, () -> {
            isFired = false;
        });
    }

    /** M11 — gunfire noise: alert every EnemyAI within alertRadius of the shot. */
    private void alertNearbyEnemies() {
        boolean server = engine.EngineContext.getServerNetwork() != null
                || engine.EngineContext.getClientNetwork() == null;
        if (!server) return;
        GameObject p = GameObject.Find("Player");
        if (p == null) return;
        EnemyAI.alertNoise(p.getGameObject_XPos(), p.getGameObject_YPos(), alertRadius);
    }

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

    private void returnToPool(GameObject parent) {
        ConsolePanel.writeLine("BulletController: Returning bullet to pool.");
        reset();
        parent.setActive(false);
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 8; }
}