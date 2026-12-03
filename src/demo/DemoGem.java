package demo;

import components.ParticleEffectComponent;
import components.SpriteComponent;
import engine.GameObject;
import engine.ScreenShake;
import engine.ScriptObject;

/**
 * A collectible gem. The player picks it up by touching it; it then
 * switches its object off, so it vanishes along with its light and collider.
 * <p>
 * Its {@link SpriteComponent} and {@link components.AnimationComponent}
 * ("spin") draw it; this script only makes the sprite bob. Give it a
 * trigger collider and, for the sparkle, a {@link ParticleEffectComponent}
 * and a {@link components.LightComponent}.
 * </p>
 */
public class DemoGem implements ScriptObject {

    /** Size of the gem in pixels (match the collider). */
    public int size = 20;
    /** How far the gem bobs up and down, in pixels. */
    public int bob = 3;

    private transient DemoGame game;
    private transient boolean collected = false;
    private transient float anim = -1f;
    private transient int restPivotY = Integer.MIN_VALUE;

    /** Called by {@link DemoGame} when a run starts. */
    void bind(DemoGame game) {
        this.game = game;
    }

    public boolean isCollected() { return collected; }

    /** Picks the gem up: it disappears with a burst of sparkles. Counts once. */
    public void collect(GameObject self) {
        if (collected) return;
        collected = true;
        ParticleEffectComponent fx = self.GetComponent(ParticleEffectComponent.class);
        if (fx != null) {
            fx.emitBurst(self.getGameObject_XPos() + size / 2f, self.getGameObject_YPos() + size / 2f);
        }
        ScreenShake.shake(1.5f, 0.08f);
        self.setActive(false);
        if (game != null) game.onGemCollected();
    }

    /** Brings the gem back for a new run. */
    void reset(GameObject self) {
        collected = false;
        self.setActive(true);
    }

    @Override
    public void Update(GameObject parent) {
        if (anim < 0f) anim = (parent.getGameObject_XPos() * 0.013f + parent.getGameObject_YPos() * 0.007f) % 6.28f;
        anim += DemoTime.delta();
        SpriteComponent sprite = parent.GetComponent(SpriteComponent.class);
        if (sprite != null) {
            if (restPivotY == Integer.MIN_VALUE) restPivotY = sprite.pivotY;
            sprite.pivotY = restPivotY + Math.round((float) Math.sin(anim * 2.6f) * bob);
        }
    }
}
