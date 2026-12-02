package demo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Draws a wall torch with a flickering flame. Pair it with a flickering
 * {@link components.LightComponent} and an ember
 * {@link components.ParticleEffectComponent} on the same object.
 */
public class DemoTorch implements ScriptObject {

    private transient float anim = -1f;

    @Override
    public void Update(GameObject parent) {
        if (anim < 0f) anim = (parent.getGameObject_XPos() * 0.37f) % 10f;
        anim += DemoTime.delta();
    }

    @Override
    public int getRenderOrder() { return 4; }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        float t = Math.max(0f, anim);
        int x = parent.getGameObject_XPos(), y = parent.getGameObject_YPos();
        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Bracket and stick
            g.setColor(new Color(0x5D4037));
            g.fillRect(x - 3, y, 6, 18);
            g.setColor(new Color(0x37474F));
            g.fillRect(x - 6, y + 12, 12, 4);
            // Flame
            float f = (float) (Math.sin(t * 17) * 0.5 + Math.sin(t * 29) * 0.5);
            float h = 16 + 3 * f;
            Path2D.Float outer = new Path2D.Float();
            outer.moveTo(x - 6, y + 1);
            outer.quadTo(x - 7, y - h * 0.5f, x + f, y - h);
            outer.quadTo(x + 7, y - h * 0.5f, x + 6, y + 1);
            outer.closePath();
            g.setColor(new Color(255, 120, 30, 230));
            g.fill(outer);
            Path2D.Float inner = new Path2D.Float();
            inner.moveTo(x - 3, y + 1);
            inner.quadTo(x - 3, y - h * 0.35f, x + f * 0.5f, y - h * 0.65f);
            inner.quadTo(x + 3, y - h * 0.35f, x + 3, y + 1);
            inner.closePath();
            g.setColor(new Color(255, 230, 140));
            g.fill(inner);
        } finally {
            g.dispose();
        }
    }
}
