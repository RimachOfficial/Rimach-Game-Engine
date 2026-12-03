package demo;

import java.awt.Color;
import java.awt.event.KeyEvent;

import components.AnimationComponent;
import components.ParticleEffectComponent;
import components.SpriteComponent;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.PlayerSpawning;
import engine.ScreenShake;
import engine.ScriptObject;

/**
 * The demo's hero. Moves with WASD or the arrow keys, dashes with Space,
 * picks up gems, gets hurt by slimes and enters the portal.
 * <p>
 * Movement goes through {@link CollisionSystem#moveAndCollide}, so the
 * tilemap's walls block it. Give the player a trigger collider: walls still
 * stop it, but slimes can reach it.
 * </p>
 * <p>
 * It draws nothing itself. Its {@link SpriteComponent} and
 * {@link AnimationComponent} show it; this script picks the clip ("idle",
 * "walk" or "dash"), faces the sprite the way it moves, and blinks it while
 * the player can't be hurt.
 * </p>
 */
public class DemoPlayer implements ScriptObject {

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Walking speed in pixels per tick (60 ticks a second). */
    public float speed = 3.0f;
    /** Dash speed in pixels per tick. */
    public float dashSpeed = 9.5f;
    /** How long a dash lasts, in seconds. */
    public float dashTime = 0.16f;
    /** Seconds for the dash meter to refill. */
    public float dashCooldown = 0.9f;
    /** Hearts. */
    public int maxHealth = 5;
    /** Seconds of invulnerability after a hit. */
    public float invulnerableTime = 1.1f;
    /** Push-back speed after a hit, in pixels per tick. */
    public float knockback = 7f;
    /** Body size in pixels (match the collider). */
    public int size = 28;

    // ==========================================
    // RUNTIME STATE
    // ==========================================

    private transient DemoGame game;
    private transient int health = -1;
    private transient float invulnerable = 0f;
    private transient float dashLeft = 0f;
    private transient float dashCharge = 1f;
    private transient float dashDirX = 1f, dashDirY = 0f;
    private transient float facingX = 1f, facingY = 0f;
    private transient float knockX = 0f, knockY = 0f;
    private transient float moveAccX = 0f, moveAccY = 0f;
    private transient float anim = 0f;
    private transient boolean moving = false;
    private transient boolean dashHeld = false;

    /** Called by {@link DemoGame} when a run starts. */
    void bind(DemoGame game) {
        this.game = game;
        if (health < 0) health = maxHealth;
    }

    // ==========================================
    // RULES
    // ==========================================

    public int getHealth() {
        return health < 0 ? maxHealth : health;
    }

    public float getDashCharge() { return dashCharge; }
    public boolean isDashing() { return dashLeft > 0f; }
    public boolean isInvulnerable() { return invulnerable > 0f; }
    public float getKnockbackX() { return knockX; }
    public float getKnockbackY() { return knockY; }

    /** Current movement speed in pixels per tick. */
    public float currentSpeed() {
        return isDashing() ? dashSpeed : speed;
    }

    /**
     * Starts a dash in the given direction (or the facing direction if it is
     * zero), if the dash meter is full.
     *
     * @return true if the dash started
     */
    public boolean tryDash(float dirX, float dirY) {
        if (getHealth() <= 0 || dashCharge < 1f || isDashing()) return false;
        float len = (float) Math.hypot(dirX, dirY);
        if (len < 0.001f) {
            dirX = facingX;
            dirY = facingY;
            len = (float) Math.hypot(dirX, dirY);
        }
        dashDirX = dirX / len;
        dashDirY = dirY / len;
        dashLeft = dashTime;
        dashCharge = 0f;
        return true;
    }

    /**
     * Hurts the player, coming from (fromX, fromY). Ignored while invulnerable
     * or dashing.
     *
     * @return true if the hit landed
     */
    public boolean takeHit(GameObject self, float fromX, float fromY) {
        if (health < 0) health = maxHealth;
        if (health <= 0 || isInvulnerable() || isDashing()) return false;
        health--;
        invulnerable = invulnerableTime;
        float cx = self.getGameObject_XPos() + size / 2f;
        float cy = self.getGameObject_YPos() + size / 2f;
        float dx = cx - fromX, dy = cy - fromY;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.001f) { dx = -facingX; dy = -facingY; len = 1f; }
        knockX = dx / len * knockback;
        knockY = dy / len * knockback;
        ScreenShake.shake(5f, 0.25f);
        burst(self, new Color(0xFF4D6D), 14);
        if (health == 0 && game != null) game.onPlayerDefeated();
        return true;
    }

    /** Runs the player's timers forward by {@code dt} seconds. */
    public void advanceTimers(float dt) {
        anim += dt;
        if (invulnerable > 0f) invulnerable = Math.max(0f, invulnerable - dt);
        if (dashLeft > 0f) {
            dashLeft = Math.max(0f, dashLeft - dt);
        } else if (dashCharge < 1f) {
            dashCharge = Math.min(1f, dashCharge + dt / dashCooldown);
        }
        float decay = (float) Math.pow(0.0001, dt); // knockback fades within about a quarter second
        knockX *= decay;
        knockY *= decay;
        if (Math.abs(knockX) < 0.05f) knockX = 0f;
        if (Math.abs(knockY) < 0.05f) knockY = 0f;
    }

    /** Puts the player back at (x, y) with full health. */
    void reset(GameObject self, int x, int y) {
        PlayerSpawning.moveTo(self, x, y);
        CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) cs.syncColliderPosition(self);
        health = maxHealth;
        invulnerable = 0f;
        dashLeft = 0f;
        dashCharge = 1f;
        knockX = knockY = 0f;
        moveAccX = moveAccY = 0f;
        SpriteComponent sprite = self.GetComponent(SpriteComponent.class);
        if (sprite != null) sprite.visible = true;
    }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    @Override
    public int getExecutionOrder() { return -10; }

    @Override
    public void FixedUpdate(GameObject parent) {
        float dt = DemoTime.delta();
        advanceTimers(dt);
        boolean playing = game == null || game.isPlaying();

        float inX = 0f, inY = 0f;
        InputManager input = InputManager.getCurrent();
        if (input != null && playing) {
            if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A)) inX -= 1f;
            if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) inX += 1f;
            if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W)) inY -= 1f;
            if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S)) inY += 1f;
            boolean dashDown = input.isKeyDown(KeyEvent.VK_SPACE);
            if (dashDown && !dashHeld && tryDash(inX, inY)) {
                ScreenShake.shake(2f, 0.1f);
                burst(parent, new Color(0x9BE7FF), 8);
            }
            dashHeld = dashDown;
        }
        float len = (float) Math.hypot(inX, inY);
        moving = len > 0f;
        if (moving) {
            inX /= len;
            inY /= len;
            facingX = inX;
            facingY = inY;
        }

        float vx, vy;
        if (isDashing()) {
            vx = dashDirX * dashSpeed;
            vy = dashDirY * dashSpeed;
        } else {
            vx = playing ? inX * speed : 0f;
            vy = playing ? inY * speed : 0f;
        }
        vx += knockX;
        vy += knockY;
        move(parent, vx, vy);

        if (playing) touchThings(parent);
    }

    @Override
    public void Update(GameObject parent) {
        // Movement and contacts happen in FixedUpdate; here the sprite catches up.
        SpriteComponent sprite = parent.GetComponent(SpriteComponent.class);
        if (sprite != null) {
            if (facingX < -0.01f) sprite.flipX = true;
            else if (facingX > 0.01f) sprite.flipX = false;
            // Blink while invulnerable
            sprite.visible = !isInvulnerable() || ((int) (anim * 14)) % 2 != 0;
        }
        AnimationComponent animation = parent.GetComponent(AnimationComponent.class);
        if (animation != null) {
            String clip = isDashing() ? "dash" : moving ? "walk" : "idle";
            if (!clip.equals(animation.currentClip)) animation.play(clip);
        }
    }

    private void move(GameObject self, float vx, float vy) {
        moveAccX += vx;
        moveAccY += vy;
        int dx = (int) moveAccX;
        int dy = (int) moveAccY;
        moveAccX -= dx;
        moveAccY -= dy;
        if (dx == 0 && dy == 0) return;
        CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(self, dx, dy);
        } else {
            self.setGameObject_XPos(self.getGameObject_XPos() + dx);
            self.setGameObject_YPos(self.getGameObject_YPos() + dy);
        }
    }

    private void touchThings(GameObject self) {
        CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs == null) return;
        for (GameObject other : cs.getOverlapping(self)) {
            if (!other.isActive()) continue;
            DemoGem gem = other.GetComponent(DemoGem.class);
            if (gem != null) {
                gem.collect(other);
                continue;
            }
            DemoSlime slime = other.GetComponent(DemoSlime.class);
            if (slime != null) {
                takeHit(self, slime.centerX(other), slime.centerY(other));
                continue;
            }
            DemoPortal portal = other.GetComponent(DemoPortal.class);
            if (portal != null) portal.enter(other);
        }
    }

    private void burst(GameObject self, Color color, int count) {
        ParticleEffectComponent fx = self.GetComponent(ParticleEffectComponent.class);
        if (fx == null) return;
        Color old = fx.startColor;
        int oldCount = fx.burstCount;
        fx.startColor = color;
        fx.burstCount = count;
        fx.emitBurst(self.getGameObject_XPos() + size / 2f, self.getGameObject_YPos() + size / 2f);
        fx.startColor = old;
        fx.burstCount = oldCount;
    }
}
