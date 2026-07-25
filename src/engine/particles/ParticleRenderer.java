package engine.particles;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Composite;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Handles rendering of particle snapshots with alpha batching and cached sprite support.
 * <p>
 * Extracted from {@code ParticleEmitter.render()} to separate the rendering concern
 * from the particle system public API.
 * </p>
 *
 * <p>All methods are static and thread-safe for use from the EDT.</p>
 */
public final class ParticleRenderer {

    private static final int SPRITE_SIZE = 64;
    private static final BufferedImage CIRCLE_SPRITE = createCircleSprite();
    private static final float SPRITE_RADIUS = SPRITE_SIZE / 2f;

    private ParticleRenderer() {}

    private static BufferedImage createCircleSprite() {
        BufferedImage img = new BufferedImage(SPRITE_SIZE, SPRITE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float cx = SPRITE_RADIUS;
            float cy = SPRITE_RADIUS;
            float radius = SPRITE_RADIUS;
            java.awt.RadialGradientPaint gradient = new java.awt.RadialGradientPaint(
                cx, cy, radius,
                new float[] { 0f, 0.7f, 1f },
                new Color[] {
                    new Color(255, 255, 255, 255),
                    new Color(255, 255, 255, 255),
                    new Color(255, 255, 255, 0)
                }
            );
            g2.setPaint(gradient);
            g2.fillOval(0, 0, SPRITE_SIZE, SPRITE_SIZE);
        } finally {
            g2.dispose();
        }
        return img;
    }

    /**
     * Renders all particles from the given snapshot. Call once per frame
     * after the camera transform has been applied.
     * <p>
     * Particles are sorted by alpha and batched to minimise
     * {@link Graphics2D#setComposite(Composite)} calls.
     * </p>
     *
     * @param g2   the graphics context to render into
     * @param snap the particle snapshot to render (may be empty)
     */
    public static void render(Graphics2D g2, ParticleSnapshot snap) {
        if (snap == null || snap.count == 0) return;

        Composite originalComposite = g2.getComposite();

        int n = snap.count;
        Integer[] indices = new Integer[n];
        for (int i = 0; i < n; i++) indices[i] = i;

        Arrays.sort(indices, (a, b) -> {
            int alphaA = Math.round(snap.alphas[a] * snap.colors[a].getAlpha());
            int alphaB = Math.round(snap.alphas[b] * snap.colors[b].getAlpha());
            return Integer.compare(alphaA >> 3, alphaB >> 3);
        });

        int lastQuantizedAlpha = -1;

        for (int idx : indices) {
            float s = snap.sizes[idx];
            if (s <= 0) continue;

            Color c = snap.colors[idx];
            int alpha = Math.round(snap.alphas[idx] * c.getAlpha());
            if (alpha <= 0) continue;

            int quantized = alpha >> 3;

            if (quantized != lastQuantizedAlpha) {
                float compositeAlpha = Math.min(1f, (quantized << 3) / 255f);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, compositeAlpha));
                lastQuantizedAlpha = quantized;
            }

            g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 255));

            int cx = Math.round(snap.xs[idx]);
            int cy = Math.round(snap.ys[idx]);
            int r = Math.round(s * 2f);
            int hs = Math.round(s);

            switch (snap.shapes[idx]) {
                case 1: // SQUARE
                    g2.fillRect(cx - hs, cy - hs, r, r);
                    break;
                case 2: { // DIAMOND
                    int[] xp = {cx, cx + hs, cx, cx - hs};
                    int[] yp = {cy - hs, cy, cy + hs, cy};
                    g2.fillPolygon(xp, yp, 4);
                    break;
                }
                default: // CIRCLE (0)
                    g2.fillOval(
                        Math.round(snap.xs[idx] - s),
                        Math.round(snap.ys[idx] - s),
                        r, r
                    );
                    break;
            }
        }

        g2.setComposite(originalComposite);
    }
}