package demo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import components.ParticleEffectComponent;
import engine.GameObject;
import engine.ScreenShake;
import engine.ScriptObject;

/**
 * A collectible gem. It bobs and glows; the player picks it up by touching
 * it. Give it a trigger collider and, for the sparkle, a
 * {@link ParticleEffectComponent} and a {@link components.LightComponent}.
 */
public class DemoGem implements ScriptObject {

    public String color = "#7CF7FF";
    /** Size of the gem in pixels (match the collider). */
    public int size = 20;

    private transient DemoGame game;
    private transient boolean collected = false;
    private transient float anim = -1f;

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
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        float t = Math.max(0f, anim);
        float cx = parent.getGameObject_XPos() + size / 2f;
        float cy = parent.getGameObject_YPos() + size / 2f - (float) Math.sin(t * 2.6f) * 3f;
        Color c = DemoArt.color(color, new Color(0x7CF7FF));
        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            DemoArt.shadow(g, parent.getGameObject_XPos() + size / 2f, parent.getGameObject_YPos() + size + 2, size * 0.7f);
            float glow = 0.5f + 0.5f * (float) Math.sin(t * 3.1f);
            int gr = Math.round(size * (1.1f + 0.2f * glow));
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 40 + Math.round(30 * glow)));
            g.fillOval(Math.round(cx - gr), Math.round(cy - gr), gr * 2, gr * 2);
            DemoArt.gem(g, cx, cy, size * 0.55f, c, glow);
        } finally {
            g.dispose();
        }
    }
}
