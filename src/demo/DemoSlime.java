package demo;

import components.AnimationComponent;
import components.SpriteComponent;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;

/**
 * A slime that wanders near its home, chases the player who comes close,
 * and gives up when the player leads it too far from home. Touching it costs
 * the player a heart. Give it a trigger collider so it can reach the player.
 * <p>
 * Its {@link SpriteComponent} and {@link AnimationComponent} ("hop" while
 * wandering, "chase" while chasing) draw it, and a child object named
 * "Alert" is switched on for a moment when it spots the player.
 * </p>
 */
public class DemoSlime implements ScriptObject {

    /** Wandering speed in pixels per tick. */
    public float speed = 1.0f;
    /** Chasing speed in pixels per tick. */
    public float chaseSpeed = 2.1f;
    /** Distance at which the slime notices the player. */
    public float sightRange = 190f;
    /** How far from home the slime will follow the player. */
    public float leashRange = 340f;
    /** Radius of the area it wanders in. */
    public float wanderRadius = 80f;
    public int width = 30;
    public int height = 24;

    private transient boolean hasHome = false;
    private transient float homeX, homeY;
    private transient boolean chasing = false;
    private transient float alert = 0f;
    private transient float wanderX, wanderY, wanderTimer = 0f;
    private transient float moveAccX = 0f, moveAccY = 0f;
    private transient float anim = 0f;
    private transient DemoGame game;
    private transient long seed = 0;
    private transient float lastDx = 1f;

    /** Called by {@link DemoGame} when a run starts; the current position becomes home. */
    void bind(DemoGame game, GameObject self) {
        this.game = game;
        if (!hasHome) setHome(self);
    }

    private void setHome(GameObject self) {
        hasHome = true;
        homeX = self.getGameObject_XPos();
        homeY = self.getGameObject_YPos();
        wanderX = homeX;
        wanderY = homeY;
        seed = (long) (homeX * 31 + homeY * 17);
    }

    public boolean isChasing() { return chasing; }
    float centerX(GameObject self) { return self.getGameObject_XPos() + width / 2f; }
    float centerY(GameObject self) { return self.getGameObject_YPos() + height / 2f; }

    /** Puts the slime back home for a new run. */
    void reset(GameObject self) {
        if (!hasHome) setHome(self);
        self.setGameObject_XPos(Math.round(homeX));
        self.setGameObject_YPos(Math.round(homeY));
        CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) cs.syncColliderPosition(self);
        chasing = false;
        alert = 0f;
        wanderTimer = 0f;
        moveAccX = moveAccY = 0f;
    }

    /**
     * Decides where to go this tick and moves there.
     *
     * @param self   the slime's object
     * @param player the player's object, or {@code null}
     * @param dt     seconds since the last tick
     * @param cs     collision system for wall-aware movement, or {@code null} to move freely
     */
    public void think(GameObject self, GameObject player, float dt, CollisionSystem cs) {
        if (!hasHome) setHome(self);
        anim += dt;
        if (alert > 0f) alert -= dt;
        float x = self.getGameObject_XPos(), y = self.getGameObject_YPos();

        boolean wasChasing = chasing;
        chasing = false;
        if (player != null) {
            float px = player.getGameObject_XPos(), py = player.getGameObject_YPos();
            float toPlayer = (float) Math.hypot(px - x, py - y);
            float homeToPlayer = (float) Math.hypot(px - homeX, py - homeY);
            chasing = toPlayer < sightRange && homeToPlayer < leashRange;
            if (chasing) {
                if (!wasChasing) alert = 0.7f;
                step(self, px - x, py - y, chaseSpeed, cs);
                return;
            }
        }

        float fromHome = (float) Math.hypot(x - homeX, y - homeY);
        if (fromHome > wanderRadius) {
            step(self, homeX - x, homeY - y, speed * 1.5f, cs);
            return;
        }
        wanderTimer -= dt;
        if (wanderTimer <= 0f) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double angle = ((seed >>> 33) % 628) / 100.0;
            double dist = ((seed >>> 20) % 1000) / 1000.0 * wanderRadius;
            wanderX = homeX + (float) (Math.cos(angle) * dist);
            wanderY = homeY + (float) (Math.sin(angle) * dist);
            wanderTimer = 1.5f + ((seed >>> 40) % 150) / 100f;
        }
        if (Math.hypot(wanderX - x, wanderY - y) > 3) {
            step(self, wanderX - x, wanderY - y, speed, cs);
        }
    }

    private void step(GameObject self, float dx, float dy, float spd, CollisionSystem cs) {
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.001f) return;
        if (Math.abs(dx) > 0.5f) lastDx = dx;
        // Slimes hop: they move in pulses, which reads as a squishy jump
        float pulse = 0.55f + 0.9f * (float) Math.max(0, Math.sin(anim * 9f));
        moveAccX += dx / len * spd * pulse;
        moveAccY += dy / len * spd * pulse;
        int mx = (int) moveAccX, my = (int) moveAccY;
        moveAccX -= mx;
        moveAccY -= my;
        if (mx == 0 && my == 0) return;
        if (cs != null) {
            cs.moveAndCollide(self, mx, my);
        } else {
            self.setGameObject_XPos(self.getGameObject_XPos() + mx);
            self.setGameObject_YPos(self.getGameObject_YPos() + my);
        }
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        if (game != null && !game.isPlaying()) {
            anim += DemoTime.delta();
            return;
        }
        GameObject player = game != null ? game.getPlayerObject() : null;
        think(parent, player, DemoTime.delta(), EngineContext.getCollisionSystem());
    }

    @Override
    public void Update(GameObject parent) {
        // Movement happens in FixedUpdate; here the sprite catches up.
        AnimationComponent animation = parent.GetComponent(AnimationComponent.class);
        if (animation != null) {
            String clip = chasing ? "chase" : "hop";
            if (!clip.equals(animation.currentClip)) animation.play(clip);
        }
        SpriteComponent sprite = parent.GetComponent(SpriteComponent.class);
        if (sprite != null) sprite.flipX = lastDx < 0f;
        for (GameObject child : parent.getChildren()) {
            if (child.Get_GameObjectName().startsWith("Alert")) child.setActive(alert > 0f);
        }
    }
}
