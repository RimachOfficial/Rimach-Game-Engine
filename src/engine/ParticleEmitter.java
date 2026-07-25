package engine;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * Static particle system for visual effects (blood, smoke, muzzle flash, dust).
 * Particles are rendered in world space — the Camera transform is applied by the caller.
 * <p>
 * Usage:
 * <pre>{@code
 * ParticleConfig blood = new ParticleConfig();
 * blood.lifetimeMin = 0.3f; blood.lifetimeMax = 0.8f;
 * blood.speedMin = 30; blood.speedMax = 100;
 * blood.startColor = Color.RED; blood.endColor = new Color(100, 0, 0, 0);
 * blood.startSize = 4; blood.endSize = 1;
 * ParticleEmitter.emitBurst(blood, 15, enemyX, enemyY);
 * }</pre>
 * </p>
 */
public final class ParticleEmitter {

    // ==========================================
    // CONFIGURATION
    // ==========================================

    /**
     * Configuration for a particle burst/call.
     * All fields are public for easy mutation before emission.
     */
    public static class ParticleConfig {
        public float lifetimeMin = 0.5f;
        public float lifetimeMax = 1.5f;
        public float speedMin = 20f;
        public float speedMax = 80f;
        public float gravity = 0f;            // Pixels/sec² (positive = downward)
        public float startSize = 4f;
        public float endSize = 1f;
        public Color startColor = Color.WHITE;
        public Color endColor = new Color(255, 255, 255, 0);
        public String texturePath = null;     // Optional (not yet implemented)
        public boolean fadeOut = true;
    }

    // ==========================================
    // INNER STATE
    // ==========================================

    private static final class Particle {
        float x, y;
        float vx, vy;
        float life;          // seconds remaining
        float maxLife;       // initial life (for interpolation)
        float size;
        float startSize, endSize;
        Color startColor, endColor;
        boolean fadeOut;
        float gravity;       // pixels/sec² per-particle gravity

        /** Returns true when this particle should be removed. */
        boolean update(float dtSec) {
            life -= dtSec;
            if (life <= 0) return true;

            x += vx * dtSec;
            y += vy * dtSec;
            vy += gravity * dtSec;  // gravity accumulates each frame

            return false;
        }

        float getAlpha() {
            if (!fadeOut) return 1f;
            float t = 1f - (life / maxLife);
            return Math.max(0f, Math.min(1f, 1f - t));
        }

        float getInterpolatedSize() {
            float t = 1f - (life / maxLife);
            return startSize + (endSize - startSize) * t;
        }

        Color getInterpolatedColor() {
            float t = 1f - (life / maxLife);
            int r = lerp(startColor.getRed(),   endColor.getRed(),   t);
            int g = lerp(startColor.getGreen(), endColor.getGreen(), t);
            int b = lerp(startColor.getBlue(),  endColor.getBlue(),  t);
            int a = lerp(startColor.getAlpha(), endColor.getAlpha(), t);
            return new Color(r, g, b, a);
        }

        private static int lerp(int a, int b, float t) {
            return Math.round(a + (b - a) * t);
        }
    }

    // ==========================================
    // STATIC STATE
    // ==========================================

    private static final ArrayList<Particle> particles = new ArrayList<>();
    private static final Random rng = new Random();

    private static float gravity = 0f;  // Default global gravity override

    // ==========================================
    // PUBLIC API
    // ==========================================

    /** Private constructor — static utility class. */
    private ParticleEmitter() {}

    /**
     * Sets a global gravity override (applied to all new particles).
     * A value of -200 makes particles float upward, +200 pulls them down.
     * Set to 0 to use each config's per-particle gravity.
     */
    public static void setGlobalGravity(float gravityPxPerSecSq) {
        gravity = gravityPxPerSecSq;
    }

    /**
     * Emits a burst of particles at (x, y) with random velocities in all directions.
     */
    public static void emitBurst(ParticleConfig config, int count, float x, float y) {
        for (int i = 0; i < count; i++) {
            float angle = rng.nextFloat() * (float) (2 * Math.PI);
            float speed = config.speedMin + rng.nextFloat() * (config.speedMax - config.speedMin);
            spawn(config, x, y, (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed);
        }
    }

    /**
     * Emits particles in a specific direction with a spread angle (in radians).
     * Example: angle = -π/2, spread = 0.5 emits downward-ish.
     */
    public static void emitDirectional(ParticleConfig config, int count,
                                        float x, float y, float angle, float spread) {
        for (int i = 0; i < count; i++) {
            float a = angle + (rng.nextFloat() - 0.5f) * spread;
            float speed = config.speedMin + rng.nextFloat() * (config.speedMax - config.speedMin);
            spawn(config, x, y, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed);
        }
    }

    /**
     * Emits particles with no velocity (spawns in place, drifts only by gravity).
     */
    public static void emit(ParticleConfig config, int count, float x, float y) {
        for (int i = 0; i < count; i++) {
            spawn(config, x, y, 0f, 0f);
        }
    }

    /**
     * Updates all particles by {@code deltaSec} seconds. Removes dead particles.
     * Call once per frame from the game loop.
     */
    public static void update(float deltaSec) {
        synchronized (particles) {
            Iterator<Particle> it = particles.iterator();
            while (it.hasNext()) {
                Particle p = it.next();
                if (p.update(deltaSec)) {
                    it.remove();
                }
            }
        }
    }

    /**
     * Renders all particles. Call once per frame after the camera transform
     * has been applied, so particles appear in world space.
     */
    public static void render(Graphics2D g2) {
        synchronized (particles) {
            for (Particle p : particles) {
                float s = p.getInterpolatedSize();
                if (s <= 0) continue;

                Color c = p.getInterpolatedColor();
                int alpha = Math.round(p.getAlpha() * c.getAlpha());
                if (alpha <= 0) continue;

                // Use a composite to respect per-particle alpha
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                    alpha / 255f));

                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
                g2.fillOval(
                    Math.round(p.x - s / 2f),
                    Math.round(p.y - s / 2f),
                    Math.round(s),
                    Math.round(s)
                );
            }
        }

        // Reset composite to default for subsequent rendering
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
    }

    /**
     * Returns the number of active particles (useful for debugging).
     */
    public static int getParticleCount() {
        synchronized (particles) {
            return particles.size();
        }
    }

    /**
     * Immediately removes all active particles.
     */
    public static void clear() {
        synchronized (particles) {
            particles.clear();
        }
    }

    // ==========================================
    // INTERNAL
    // ==========================================

    private static void spawn(ParticleConfig config, float x, float y, float vx, float vy) {
        Particle p = new Particle();
        p.x = x;
        p.y = y;
        p.vx = vx;
        p.vy = vy;
        p.life = config.lifetimeMin + rng.nextFloat() * (config.lifetimeMax - config.lifetimeMin);
        p.maxLife = p.life;
        p.startSize = config.startSize;
        p.endSize = config.endSize;
        p.size = config.startSize;
        p.startColor = config.startColor;
        p.endColor = config.endColor;
        p.fadeOut = config.fadeOut;

        // Use global gravity if set, otherwise per-config gravity
        p.gravity = (gravity != 0f) ? gravity : config.gravity;

        synchronized (particles) {
            particles.add(p);
        }
    }
}