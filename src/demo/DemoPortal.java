package demo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import components.LightComponent;
import components.ParticleEffectComponent;
import engine.GameObject;
import engine.ScriptObject;

/**
 * The exit. Closed until every gem is collected; once open it swirls, lights
 * up and sheds particles, and stepping into it wins the run. Give it a trigger
 * collider, and optionally a {@link LightComponent} and a
 * {@link ParticleEffectComponent} (switched on when it opens), on the portal
 * or on a child placed at its centre.
 */
public class DemoPortal implements ScriptObject {

    /** Diameter in pixels (match the collider). */
    public int size = 56;
    public String color = "#B388FF";

    private transient boolean open = false;
    private transient DemoGame game;
    private transient GameObject self;
    private transient float anim = 0f;
    private transient float openedAt = -1f;

    /** Called by {@link DemoGame} when a run starts. */
    void bind(DemoGame game, GameObject self) {
        this.game = game;
        this.self = self;
        applyEffects();
    }

    public boolean isOpen() { return open; }

    /** Opens the portal. */
    public void open() {
        if (open) return;
        open = true;
        openedAt = anim;
        applyEffects();
    }

    /** Closes the portal for a new run. */
    public void close() {
        open = false;
        applyEffects();
    }

    /** The player stepped into the portal. */
    public void enter(GameObject portalObj) {
        if (open && game != null) game.onPortalEntered();
    }

    private void applyEffects() {
        if (self == null) return;
        ParticleEffectComponent fx = find(self, ParticleEffectComponent.class);
        if (fx != null) fx.emitOnUpdate = open;
        LightComponent light = find(self, LightComponent.class);
        if (light != null) {
            light.intensity = open ? 1.0f : 0.25f;
            light.radius = open ? 190f : 70f;
        }
    }

    /** The component on the portal itself, or on one of its children (e.g. a centred "core"). */
    private static <T extends ScriptObject> T find(GameObject obj, Class<T> type) {
        T own = obj.GetComponent(type);
        if (own != null) return own;
        for (GameObject child : obj.getChildren()) {
            T found = child.GetComponent(type);
            if (found != null) return found;
        }
        return null;
    }

    @Override
    public void Update(GameObject parent) {
        anim += DemoTime.delta();
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        float cx = parent.getGameObject_XPos() + size / 2f;
        float cy = parent.getGameObject_YPos() + size / 2f;
        Color c = DemoArt.color(color, new Color(0xB388FF));
        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Stone ring
            int r = size / 2;
            g.setColor(new Color(0x2A2833));
            g.fillOval(Math.round(cx - r - 6), Math.round(cy - r - 6), size + 12, size + 12);
            g.setColor(new Color(0x4A4657));
            g.setStroke(new BasicStroke(4f));
            g.drawOval(Math.round(cx - r - 4), Math.round(cy - r - 4), size + 8, size + 8);
            // Rune stones around the ring light up when open
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                int sx = Math.round(cx + (float) Math.cos(a) * (r + 4)) - 3;
                int sy = Math.round(cy + (float) Math.sin(a) * (r + 4)) - 3;
                g.setColor(open ? new Color(0xE1D1FF) : new Color(0x5E5970));
                g.fillOval(sx, sy, 6, 6);
            }
            if (!open) {
                g.setColor(new Color(0x15131C));
                g.fillOval(Math.round(cx - r), Math.round(cy - r), size, size);
                return;
            }
            float grow = Math.min(1f, (anim - openedAt) / 0.6f);
            float rr = r * grow;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 200));
            g.fillOval(Math.round(cx - rr), Math.round(cy - rr), Math.round(rr * 2), Math.round(rr * 2));
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < 3; i++) {
                float k = (i + 1) / 4f;
                int ri = Math.round(rr * (1f - k * 0.6f));
                int start = Math.round((anim * (160 + i * 70)) % 360);
                g.setColor(new Color(255, 255, 255, 170 - i * 40));
                g.drawArc(Math.round(cx - ri), Math.round(cy - ri), ri * 2, ri * 2, start, 200);
            }
            g.setColor(new Color(255, 255, 255, 220));
            int core = Math.max(4, Math.round(rr * 0.25f));
            g.fillOval(Math.round(cx - core / 2f), Math.round(cy - core / 2f), core, core);
        } finally {
            g.dispose();
        }
    }
}
