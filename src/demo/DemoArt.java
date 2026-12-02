package demo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;

/** Small vector drawings shared by the demo's scripts and HUD. */
final class DemoArt {

    private DemoArt() {}

    /** A diamond-shaped gem centred on (cx, cy). */
    static void gem(Graphics2D g, float cx, float cy, float r, Color color, float shimmer) {
        Path2D.Float body = new Path2D.Float();
        body.moveTo(cx, cy - r);
        body.lineTo(cx + r * 0.8f, cy - r * 0.2f);
        body.lineTo(cx, cy + r);
        body.lineTo(cx - r * 0.8f, cy - r * 0.2f);
        body.closePath();
        g.setColor(color.darker());
        g.fill(body);
        Path2D.Float face = new Path2D.Float();
        face.moveTo(cx, cy - r);
        face.lineTo(cx + r * 0.8f, cy - r * 0.2f);
        face.lineTo(cx, cy + r * 0.15f);
        face.lineTo(cx - r * 0.8f, cy - r * 0.2f);
        face.closePath();
        g.setColor(color);
        g.fill(face);
        g.setColor(new Color(255, 255, 255, 150 + Math.round(100 * shimmer)));
        g.fillOval(Math.round(cx - r * 0.35f), Math.round(cy - r * 0.6f),
            Math.max(2, Math.round(r * 0.3f)), Math.max(2, Math.round(r * 0.3f)));
    }

    /** A heart in the box (x, y, size), filled or as an empty outline. */
    static void heart(Graphics2D g, int x, int y, int size, boolean full) {
        Path2D.Float p = new Path2D.Float();
        float s = size;
        p.moveTo(x + s / 2, y + s * 0.95f);
        p.curveTo(x - s * 0.1f, y + s * 0.5f, x + s * 0.05f, y - s * 0.1f, x + s / 2, y + s * 0.25f);
        p.curveTo(x + s * 0.95f, y - s * 0.1f, x + s * 1.1f, y + s * 0.5f, x + s / 2, y + s * 0.95f);
        p.closePath();
        if (full) {
            g.setColor(new Color(0xFF4D6D));
            g.fill(p);
            g.setColor(new Color(255, 255, 255, 140));
            g.fillOval(Math.round(x + s * 0.22f), Math.round(y + s * 0.22f),
                Math.max(2, Math.round(s * 0.18f)), Math.max(2, Math.round(s * 0.18f)));
        } else {
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(p);
        }
        g.setColor(new Color(40, 10, 20));
        g.setStroke(new BasicStroke(Math.max(1f, s / 12f)));
        g.draw(p);
    }

    /** A soft dark ellipse under an object. */
    static void shadow(Graphics2D g, float cx, float bottom, float w) {
        g.setColor(new Color(0, 0, 0, 90));
        g.fillOval(Math.round(cx - w / 2), Math.round(bottom - w * 0.12f), Math.round(w), Math.round(w * 0.28f));
    }

    /**
     * The part of the world being drawn: the clip if the target has one (the
     * editor's scene view), otherwise the game camera's view, otherwise
     * {@code null} (draw everything).
     */
    static java.awt.Rectangle visibleArea(Graphics2D g) {
        java.awt.Rectangle clip = g.getClipBounds();
        if (clip != null) return clip;
        engine.Camera cam = engine.Camera.getCurrent();
        return cam != null ? cam.getViewBounds() : null;
    }

    /** Parses "#RRGGBB", falling back to {@code fallback}. */
    static Color color(String hex, Color fallback) {
        try {
            return Color.decode(hex);
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
