package engine;

import engine.particles.Particle;
import engine.particles.ParticleConfig;
import engine.particles.ParticleShape;
import engine.particles.ParticleSimulator;
import engine.particles.ParticleRenderer;
import engine.particles.ParticleSnapshot;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.Random;

/**
 * Static particle system for visual effects (blood, smoke, muzzle flash, dust).
 * <p>
 * <b>Thread safety:</b> Particles are simulated on a dedicated single-threaded
 * scheduled executor ({@link ParticleSimulator}). The render list is a snapshot
 * taken periodically so the EDT/game thread never blocks on particle physics.
 * Emit calls are thread-safe (queued via {@link java.util.concurrent.ConcurrentLinkedQueue}).
 * </p>
 * <p>
 * <b>Optimisation:</b> Particles are drawn using a pre-rendered circular sprite
 * (soft gradient cached in a {@link BufferedImage}) to avoid expensive per-particle
 * {@code fillOval()} calls. Particles are batched by alpha value so that
 * {@link Graphics2D#setComposite(AlphaComposite)} is called at most once per
 * distinct alpha group, rather than once per particle.
 * </p>
 * Particles are rendered in world space — the Camera transform is applied by the caller.
 *
 * <h3>Backward Compatibility</h3>
 * The inner classes {@link ParticleEmitter.ParticleConfig}, {@link ParticleEmitter.Particle},
 * and {@link ParticleEmitter.RenderSnapshot} extend the equivalent top-level classes in
 * {@code engine.particles} so existing code that references them via the old path continues
 * to work. New code should import the top-level classes directly.
 */
public final class ParticleEmitter {

    // ==========================================
    // BACKWARD-COMPATIBLE INNER CLASSES
    // ==========================================

    /**
     * Backward-compatible alias for {@link engine.particles.ParticleShape}.
     */
    public static final class ParticleShapeAlias {
        public static final ParticleShape CIRCLE = ParticleShape.CIRCLE;
        public static final ParticleShape SQUARE = ParticleShape.SQUARE;
        public static final ParticleShape DIAMOND = ParticleShape.DIAMOND;

        private ParticleShapeAlias() {}

        public static ParticleShape valueOf(String name) {
            return ParticleShape.valueOf(name);
        }
    }

    /**
     * Configuration for a particle burst/call.
     * Extends {@link engine.particles.ParticleConfig} for backward compatibility.
     */
    public static class ParticleConfig extends engine.particles.ParticleConfig {
        public ParticleConfig() {
            super();
        }
    }

    /**
     * A single particle. Extends {@link engine.particles.Particle} for backward compatibility.
     */
    public static final class Particle extends engine.particles.Particle {
        // All methods inherited from engine.particles.Particle
    }

    /**
     * A snapshot of particle positions and rendering state for the render thread.
     * Extends {@link engine.particles.ParticleSnapshot} for backward compatibility.
     */
    public static final class RenderSnapshot extends engine.particles.ParticleSnapshot {
        public RenderSnapshot(float[] xs, float[] ys, float[] sizes,
                              Color[] colors, float[] alphas, int[] shapes, int count) {
            super(xs, ys, sizes, colors, alphas, shapes, count);
        }
    }

    // ==========================================
    // STATIC STATE
    // ==========================================

    private static final Random rng = new Random();
    private static float gravity = 0f;  // Default global gravity override

    // ==========================================
    // LIFECYCLE
    // ==========================================

    private ParticleEmitter() {}

    /**
     * Starts the background particle simulation thread if not already running.
     * Delegates to {@link ParticleSimulator#ensureRunning()}.
     */
    public static synchronized void startBackgroundThread() {
        ParticleSimulator.ensureRunning();
    }

    /**
     * Stops the particle simulation thread and clears all particles.
     * Delegates to {@link ParticleSimulator#shutdown()}.
     */
    public static void shutdown() {
        ParticleSimulator.shutdown();
    }

    // ==========================================
    // PUBLIC API — Thread-safe
    // ==========================================

    public static void setGlobalGravity(float gravityPxPerSecSq) {
        gravity = gravityPxPerSecSq;
    }

    /**
     * Emits a burst of particles at (x, y) with random velocities in all directions.
     */
    public static void emitBurst(engine.particles.ParticleConfig config, int count, float x, float y) {
        for (int i = 0; i < count; i++) {
            float angle = rng.nextFloat() * (float) (2 * Math.PI);
            float speed = config.speedMin + rng.nextFloat() * (config.speedMax - config.speedMin);
            spawn(config, x, y, (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed);
        }
    }

    /**
     * Emits particles in a specific direction with a spread angle (in radians).
     */
    public static void emitDirectional(engine.particles.ParticleConfig config, int count,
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
    public static void emit(engine.particles.ParticleConfig config, int count, float x, float y) {
        for (int i = 0; i < count; i++) {
            spawn(config, x, y, 0f, 0f);
        }
    }

    /**
     * Returns the most recent render snapshot.
     * Delegates to {@link ParticleSimulator#getCurrentSnapshot()}.
     */
    public static ParticleSnapshot getRenderSnapshot() {
        return ParticleSimulator.getCurrentSnapshot();
    }

    /**
     * Renders all particles. Call once per frame after the camera transform
     * has been applied, so particles appear in world space.
     * <p>
     * Delegates to {@link ParticleRenderer#render(Graphics2D, ParticleSnapshot)}.
     * </p>
     */
    public static void render(Graphics2D g2) {
        ParticleRenderer.render(g2, ParticleSimulator.getCurrentSnapshot());
    }

    /**
     * Returns the number of active particles (useful for debugging).
     * <p>
     * If the background simulator thread isn't running, this drains pending
     * spawns synchronously so the count is accurate immediately after emit.
     * </p>
     */
    public static int getParticleCount() {
        if (!ParticleSimulator.isRunning()) {
            engine.particles.Particle p;
            boolean changed = false;
            while ((p = ParticleSimulator.spawnQueue.poll()) != null) {
                synchronized (ParticleSimulator.particles) {
                    ParticleSimulator.particles.add(p);
                }
                changed = true;
            }
            if (changed) {
                synchronized (ParticleSimulator.particles) {
                    ParticleSimulator.setCurrentSnapshot(
                        ParticleSimulator.buildSnapshot(ParticleSimulator.particles));
                }
            }
        }
        return ParticleSimulator.getCurrentSnapshot().count;
    }

    /**
     * Synchronously updates particles by the given delta time.
     * Delegates to {@link ParticleSimulator#updateSync(float)}.
     */
    public static void update(float deltaSec) {
        ParticleSimulator.updateSync(deltaSec);
    }

    /**
     * Immediately removes all active particles.
     * Delegates to {@link ParticleSimulator#clearAll()}.
     */
    public static void clear() {
        ParticleSimulator.clearAll();
    }

    // ==========================================
    // INTERNAL — Thread-safe spawn
    // ==========================================

    private static void spawn(engine.particles.ParticleConfig config, float x, float y, float vx, float vy) {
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
        p.gravity = (gravity != 0f) ? gravity : config.gravity;
        p.shape = config.shape;

        ParticleSimulator.spawnQueue.add(p);
    }
}
