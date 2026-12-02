package engine;

import engine.particles.ParticleShape;
import engine.particles.ParticleSimulator;
import engine.particles.ParticleRenderer;
import engine.particles.ParticleSnapshot;

import java.awt.Graphics2D;
import java.util.Random;

/**
 * Static particle system for visual effects (blood, smoke, muzzle flash, dust).
 * <p>
 * <b>Thread safety:</b> Particles are simulated on a dedicated single-threaded
 * scheduled executor ({@link ParticleSimulator}). The render list is a snapshot
 * taken periodically so the EDT/game thread never blocks on particle physics.
 * Emit calls are thread-safe (queued via a lock-free spawn queue).
 * </p>
 * <p>
 * <b>Optimisation:</b> Uses Structure-of-Arrays (SoA) internally for cache-friendly
 * sequential access. Rendering is done via direct pixel buffer manipulation
 * (no per-particle Java2D draw calls).
 * </p>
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
     */
    public static class ParticleConfig extends engine.particles.ParticleConfig {
        public ParticleConfig() {
            super();
        }
    }

    /**
     * A snapshot of particle positions and rendering state for the render thread.
     */
    public static final class RenderSnapshot extends engine.particles.ParticleSnapshot {
        public RenderSnapshot(float[] xs, float[] ys, float[] sizes,
                              int[] colors, float[] alphas, int[] shapes, int count) {
            super(xs, ys, sizes, colors, alphas, shapes, count);
        }
    }

    // ==========================================
    // STATIC STATE
    // ==========================================

    private static final Random rng = new Random();
    private static float gravity = 0f;  // Default global gravity override

    private ParticleEmitter() {}

    /**
     * Starts the background particle simulation thread if not already running.
     */
    public static synchronized void startBackgroundThread() {
        ParticleSimulator.ensureRunning();
    }

    /**
     * Stops the particle simulation thread and clears all particles.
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
     */
    public static ParticleSnapshot getRenderSnapshot() {
        return ParticleSimulator.getCurrentSnapshot();
    }

    /**
     * Renders all particles directly into a screen-space pixel buffer.
     * Must be called with g2 in screen space (camera transform undone).
     */
    public static void render(Graphics2D g2) {
        Camera cam = Camera.getCurrent();
        if (cam == null) return;
        // Tell the simulator what is visible; it ignores unchanged views.
        float zoom = cam.getZoom() > 0 ? cam.getZoom() : 1f;
        ParticleSimulator.setView(cam.getX(), cam.getY(),
            cam.getViewportWidth() / zoom, cam.getViewportHeight() / zoom);
        ParticleSnapshot snap = ParticleSimulator.getCurrentSnapshot();
        if (snap == null || snap.count == 0) return;

        ParticleRenderer.renderBuffer(g2, snap,
            cam.getX(), cam.getY(), cam.getZoom(),
            ScreenShake.getOffsetX(), ScreenShake.getOffsetY(),
            cam.getViewportWidth(), cam.getViewportHeight());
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
            ParticleSimulator.updateSync(0f);
        }
        return ParticleSimulator.getParticleCount();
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
     */
    public static void clear() {
        ParticleSimulator.clearAll();
    }

    // ==========================================
    // INTERNAL — Thread-safe spawn via SoA queue
    // ==========================================

    private static void spawn(engine.particles.ParticleConfig config, float x, float y, float vx, float vy) {
        float life = config.lifetimeMin + rng.nextFloat() * (config.lifetimeMax - config.lifetimeMin);
        float g = (gravity != 0f) ? gravity : config.gravity;
        ParticleSimulator.addParticle(
            x, y, vx, vy,
            life,
            config.startSize,
            config.endSize,
            config.startColor.getRGB(),
            config.endColor.getRGB(),
            config.fadeOut,
            g,
            config.shape.ordinal()
        );
    }
}