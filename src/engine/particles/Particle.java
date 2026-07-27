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
    public int startColorPacked; // packed ARGB: 0xAARRGGBB
    public int endColorPacked;   // packed ARGB: 0xAARRGGBB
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

    /**
     * Returns the interpolated color as a packed ARGB int (0xAARRGGBB).
     * Avoids allocating a new Color object per particle per frame.
     */
    public int getPackedColor() {
        float t = 1f - (life / maxLife);
        int sa = (startColorPacked >> 24) & 0xFF;
        int sr = (startColorPacked >> 16) & 0xFF;
        int sg = (startColorPacked >> 8) & 0xFF;
        int sb = startColorPacked & 0xFF;

        int ea = (endColorPacked >> 24) & 0xFF;
        int er = (endColorPacked >> 16) & 0xFF;
        int eg = (endColorPacked >> 8) & 0xFF;
        int eb = endColorPacked & 0xFF;

        int r = lerp(sr, er, t);
        int g = lerp(sg, eg, t);
        int b = lerp(sb, eb, t);
        int a = lerp(sa, ea, t);

        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Convenience: returns full alpha-packed color with extraAlpha pre-applied.
     */
    public int getPackedColorWithAlpha(float extraAlpha) {
        int c = getPackedColor();
        int a = Math.round(((c >> 24) & 0xFF) * extraAlpha);
        a = Math.max(0, Math.min(255, a));
        return (a << 24) | (c & 0x00FFFFFF);
    }

    public Color getInterpolatedColor() {
        int packed = getPackedColor();
        return new Color(packed, true);
    }

    public static int lerp(int a, int b, float t) {
        return Math.round(MathUtils.lerp(a, b, t));
    }
}