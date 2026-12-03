package userScripts;

import components.AnimationComponent;
import components.ParticleEffectComponent;
import components.SFXPlayerComponent;
import components.SpriteComponent;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.ObjectPool;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import main.ConsolePanel;

/**
 * Full-Featured Player Controller Script
 * 
 * Demonstrates:
 *   - Arrow key / WASD movement using engine CollisionSystem.moveAndCollide()
 *   - Overlap detection via CollisionSystem.getOverlapping()
 *   - Sprint modifier (hold Shift)
 *   - On-screen status info
 *   - Timer-based messages
 *   - Shooting (Space or left click) from an ObjectPool of BulletController objects,
 *     with the player's SFXPlayerComponent as the gun sound and its
 *     ParticleEffectComponent as the muzzle flash
 *   - Driving an AnimationComponent (idle / walk clips) and facing the way it walks
 */
public class PlayerController implements ScriptObject {

    /** Draw the "Player" / "SPRINTING" text above the player. */
    public boolean showLabel = true;

    /**
     * Name prefix of the bullets the gun fires. The scene holds them, switched
     * off, and they form the gun's pool. Empty = no gun.
     */
    public String bulletPrefix = "";

    /** Name prefix of what bullets damage. */
    public String bulletTarget = "Enemy";

    /** How far in front of the player a bullet starts, in pixels (clear of the player's collider). */
    public int muzzleDistance = 20;

    /** Seconds between shots. */
    public float fireCooldown = 0.2f;

    /** Animation clips played while standing and walking (if the object has an AnimationComponent). */
    public String idleClip = "idle";
    public String walkClip = "walk";

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int speed = 5;
    public int sprintSpeed = 8;
    public Color labelColor = Color.CYAN;

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient boolean welcomeSent = false;

    // Facing direction (last direction moved), used to aim the gun
    private transient int faceX = 1, faceY = 0;
    private transient boolean moving = false;
    private transient float fireTimer = 0f;
    private transient ObjectPool<GameObject> gun;
    private transient final Deque<GameObject> inFlight = new ArrayDeque<>();

    @Override
    public void EarlyUpdate(GameObject parent) {
        if (!welcomeSent) {
            welcomeSent = true;
            TimerManager.delay(1.0f, () -> {
                ConsolePanel.writeLine("PlayerController: Ready! Use arrow keys or WASD to move. Hold Shift to sprint.");
            });
        }
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // ---------------------------------------------------------------
        // COLLISION & PHYSICS — runs in FixedUpdate before Update
        // ---------------------------------------------------------------
        InputManager input = InputManager.getCurrent();
        moving = false;
        if (input == null) return;
        fireTimer -= EngineContext.getDeltaSec();
        HealthSystem health = parent.GetComponent(HealthSystem.class);
        if (health != null && health.isDead) return;   // the dead don't walk or shoot

        if (!bulletPrefix.isEmpty() && input.wasMousePressed(MouseEvent.BUTTON1)) {
            aimAt(parent, input.getMouseX(), input.getMouseY());   // a click or tap shoots toward it
            shoot(parent);
        } else if (!bulletPrefix.isEmpty() && input.wasKeyPressed(KeyEvent.VK_SPACE)) {
            shoot(parent);   // Space shoots the way the player faces
        }

        // Determine current speed (sprint if Shift held)
        boolean sprinting = input.isKeyDown(KeyEvent.VK_SHIFT);
        int currentSpeed = sprinting ? sprintSpeed : speed;

        // Read input
        int dx = 0, dy = 0;
        if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A))  dx = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) dx = currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W))    dy = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S))  dy = currentSpeed;

        if (dx == 0 && dy == 0) return;
        moving = true;
        faceX = Integer.signum(dx);
        faceY = Integer.signum(dy);

        // Move with per-axis slide against tilemap and entities — handled by engine
        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(parent, dx, dy);

            // Detect overlapping objects for damage/triggers (read-only)
            List<GameObject> overlapping = cs.getOverlapping(parent);
            for (GameObject other : overlapping) {
                if (other == parent) continue;
                if (isEnemy(other)) {
                    parent.SendMessage("TakeDamage", 10);
                }
            }
        } else {
            // Fallback if no collision system: move directly
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dx);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dy);
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Look: walk/idle clip, and face the way we last walked
        AnimationComponent anim = parent.GetComponent(AnimationComponent.class);
        if (anim != null) {
            String clip = moving ? walkClip : idleClip;
            if (clip != null && !clip.equals(anim.currentClip) && anim.getClip(clip) != null) {
                anim.play(clip);
            }
        }
        SpriteComponent sprite = parent.GetComponent(SpriteComponent.class);
        if (sprite != null && faceX != 0) {
            sprite.flipX = faceX < 0;
        }
    }

    // ==========================================
    // GUN
    // ==========================================

    /** Fires one bullet from the pool the way the player faces. */
    /** Turns the player toward a screen point (one of 8 directions), for a click or tap. */
    private void aimAt(GameObject parent, int screenX, int screenY) {
        engine.Camera cam = engine.Camera.getCurrent();
        if (cam == null) return;
        float dx = cam.screenToWorldX(screenX) - parent.getGameObject_XPos();
        float dy = cam.screenToWorldY(screenY) - parent.getGameObject_YPos();
        if (dx * dx + dy * dy < 1f) return;
        int octant = Math.floorMod(Math.round((float) Math.atan2(dy, dx) / (float) (Math.PI / 4)), 8);
        int[][] dirs = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
        faceX = dirs[octant][0];
        faceY = dirs[octant][1];
    }

    private void shoot(GameObject parent) {
        if (fireTimer > 0f) return;
        ObjectPool<GameObject> pool = gun();
        if (pool == null) return;
        GameObject bullet = pool.request();
        BulletController bc = bullet != null ? bullet.GetComponent(BulletController.class) : null;
        if (bc == null) return;
        fireTimer = fireCooldown;
        inFlight.remove(bullet);
        inFlight.addLast(bullet);
        bullet.setGameObject_XPos(parent.getGameObject_XPos() + faceX * muzzleDistance);
        bullet.setGameObject_YPos(parent.getGameObject_YPos() + faceY * muzzleDistance);
        bc.fire(faceX, faceY, bulletTarget, parent, b -> {
            inFlight.remove(b);
            gun.returnObject(b);
        });
        // Gun sound and a muzzle flash, if the player has them
        SFXPlayerComponent sfx = parent.GetComponent(SFXPlayerComponent.class);
        if (sfx != null) sfx.trigger = true;
        ParticleEffectComponent flash = parent.GetComponent(ParticleEffectComponent.class);
        if (flash != null) flash.emitDirectional(bullet, (float) Math.atan2(faceY, faceX), 0.6f);
    }

    /**
     * The gun's pool: the scene's bullets, all asleep at first. When every
     * bullet is in flight, the oldest one is fired again.
     */
    private ObjectPool<GameObject> gun() {
        if (gun != null) return gun;
        if (EngineContext.getActiveScene() == null) return null;
        gun = new ObjectPool<>(() -> {
            GameObject oldest = inFlight.pollFirst();
            if (oldest != null) {
                BulletController bc = oldest.GetComponent(BulletController.class);
                if (bc != null) bc.reset();
            }
            return oldest;
        });
        for (GameObject o : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            if (o.Get_GameObjectName().startsWith(bulletPrefix) && o.GetComponent(BulletController.class) != null) {
                gun.returnObject(o);
            }
        }
        return gun;
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // Network input is sent centrally by StandalonePlayer's game loop.
        // This LateUpdate is intentionally left empty to avoid double-sending.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showLabel) return;
        g2.setColor(labelColor);
        g2.drawString("Player", parent.getGameObject_XPos() - 10, parent.getGameObject_YPos() - 25);

        InputManager input = InputManager.getCurrent();
        if (input != null && input.isKeyDown(KeyEvent.VK_SHIFT)) {
            g2.setColor(Color.YELLOW);
            g2.drawString("SPRINTING", parent.getGameObject_XPos() - 15, parent.getGameObject_YPos() - 40);
        }
    }

    /**
     * Checks whether the given GameObject should be treated as an enemy.
     */
    private boolean isEnemy(GameObject obj) {
        if (obj == null) return false;
        String name = obj.Get_GameObjectName();
        return name != null && (name.startsWith("Enemy") || name.startsWith("enemy"));
    }

    @Override
    public int getExecutionOrder() { return -8; }

    @Override
    public int getRenderOrder() { return 5; }
}