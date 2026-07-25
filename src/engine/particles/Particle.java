package engine.particles;

import engine.MathUtils;
import java.awt.Color;

/**
 * A single particle data object used by the particle simulation system.
 * <p>
 * This is a pure data + pure-logic class. Particles are created by
 * {@link ParticleEmitter} and simulated by {@link ParticleSimulator}.
 * </p>
 */
public class Particle {

    public float x, y;
    public float vx, vy;
    public float life;          // seconds remaining
    public float maxLife;       // initial life (for interpolation)
    public float size;
    public float startSize, endSize;
    public Color startColor, endColor;
    public boolean fadeOut;
    public float gravity;       // pixels/sec² per-particle gravity
    public ParticleShape shape = ParticleShape.CIRCLE;

    /** Returns true when this particle should be removed. */
    public boolean update(float dtSec) {
        life -= dtSec;
        if (life <= 0) return true;

        x += vx * dtSec;
        y += vy * dtSec;
        vy += gravity * dtSec;  // gravity accumulates each frame

        return false;
    }

    public float getAlpha() {
        if (!fadeOut) return 1f;
        float t = 1f - (life / maxLife);
        return Math.max(0f, Math.min(1f, 1f - t));
    }

    public float getInterpolatedSize() {
        float t = 1f - (life / maxLife);
        return startSize + (endSize - startSize) * t;
    }

    public Color getInterpolatedColor() {
        float t = 1f - (life / maxLife);
        int r = lerp(startColor.getRed(),   endColor.getRed(),   t);
        int g = lerp(startColor.getGreen(), endColor.getGreen(), t);
        int b = lerp(startColor.getBlue(),  endColor.getBlue(),  t);
        int a = lerp(startColor.getAlpha(), endColor.getAlpha(), t);
        return new Color(r, g, b, a);
    }

    public static int lerp(int a, int b, float t) {
        return Math.round(MathUtils.lerp(a, b, t));
    }
}
