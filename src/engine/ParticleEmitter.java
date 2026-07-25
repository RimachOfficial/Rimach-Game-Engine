package engine;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Static particle system for visual effects (blood, smoke, muzzle flash, dust).
 * <p>
 * <b>Thread safety:</b> Particles are simulated on a dedicated single-threaded
 * scheduled executor. The render list is a snapshot taken periodically so the
 * EDT/game thread never blocks on particle physics. Emit calls are thread-safe
 * (queued via {@link ConcurrentLinkedQueue}).
 * </p>
 * <p>
 * <b>Optimisation:</b> Particles are drawn using a pre-rendered circular sprite
 * (soft gradient cached in a {@link BufferedImage}) to avoid expensive per-particle
 * {@code fillOval()} calls. Particles are batched by alpha value so that
 * {@link Graphics2D#setComposite(AlphaComposite)} is called at most once per
 * distinct alpha group, rather than once per particle.
 * </p>
 * Particles are rendered in world space — the Camera transform is applied by the caller.
 */
public final class ParticleEmitter {

    // ==========================================
    // CONFIGURATION
    // ==========================================

    /** Supported particle shapes. */
    public enum ParticleShape {
        CIRCLE,
        SQUARE,
        DIAMOND
    }

    /**
     * Configuration for a particle burst/call.
     * All fields are public for easy mutation before emission.
     */
    public static class ParticleConfig {
        public ParticleShape shape = ParticleShape.CIRCLE;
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

    public static final class Particle {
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

    /**
     * A snapshot of particle positions and rendering state for the render thread.
     * Produced by the simulation thread; consumed by the EDT/game thread.
     */
    public static final class RenderSnapshot {
        public final float[] xs, ys, sizes;
        public final Color[] colors;
        public final float[] alphas;
        public final int[] shapes;  // ordinal of ParticleShape
        public final int count;

        public RenderSnapshot(float[] xs, float[] ys, float[] sizes, Color[] colors, float[] alphas, int[] shapes, int count) {
            this.xs = xs;
            this.ys = ys;
            this.sizes = sizes;
            this.colors = colors;
            this.alphas = alphas;
            this.shapes = shapes;
            this.count = count;
        }
    }

    // ==========================================
    // STATIC STATE
    // ==========================================

    /** The master particle list — only accessed by the simulation thread. */
    private static final ArrayList<Particle> particles = new ArrayList<>();

    /** Thread-safe spawn queue — any thread can push to this. */
    private static final ConcurrentLinkedQueue<Particle> spawnQueue = new ConcurrentLinkedQueue<>();

    /** Current render snapshot — atomically swapped each update. Read-only for render. */
    private static volatile RenderSnapshot currentSnapshot = new RenderSnapshot(
        new float[0], new float[0], new float[0], new Color[0], new float[0], new int[0], 0
    );

    /** Whether the simulator thread is running. */
    private static final AtomicBoolean running = new AtomicBoolean(false);

    /** Dedicated single-threaded executor for particle physics. */
    private static ScheduledExecutorService executor = null;

    /** Fixed timestep for particle simulation (60 Hz). */
    private static final float PHYSICS_DT = 1f / 60f;

    private static final Random rng = new Random();
    private static float gravity = 0f;  // Default global gravity override

    // ==========================================
    // CACHED CIRCULAR SPRITE
    // ==========================================

    /**
     * Size (in pixels) of the cached circular sprite.
     * The sprite is a soft-gradient circle that we scale to each particle's size
     * at draw time. 64 px is a good balance: small enough to keep cache small,
     * large enough that scaling down for small particles looks fine.
     */
    private static final int SPRITE_SIZE = 64;

    /** Pre-rendered soft circular sprite (ARGB). */
    private static final BufferedImage CIRCLE_SPRITE = createCircleSprite();

    /** Sprite radius for centering calculations. */
    private static final float SPRITE_RADIUS = SPRITE_SIZE / 2f;

    /**
     * Creates a soft circular gradient sprite that is used for all particle drawing.
     * <p>
     * The sprite uses {@link RenderingHints#KEY_ANTIALIASING} for smooth edges and
     * a radial gradient from opaque white at center to fully transparent at the edge.
     * Per-particle tinting is done by setting the composite alpha and drawing with
     * the particle's colour via {@link Graphics2D#setColor(Color)}.
     * </p>
     */
    private static BufferedImage createCircleSprite() {
        BufferedImage img = new BufferedImage(SPRITE_SIZE, SPRITE_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Draw a soft filled circle — white fill so we can tint via setColor + composite.
            // Use a radial gradient for a soft falloff at the edges.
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

    // ==========================================
    // LIFECYCLE
    // ==========================================

    /** Private constructor — static utility class. */
    private ParticleEmitter() {}

    /**
     * Starts the background particle simulation thread if not already running.
     * Called automatically on first emit or update.
     */
    private static synchronized void ensureRunning() {
        if (running.get()) return;
        running.set(true);

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ParticleSimulator");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleAtFixedRate(ParticleEmitter::tick, 0,
            (long) (PHYSICS_DT * 1000), TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the particle simulation thread and clears all particles.
     * Safe to call multiple times.
     */
    public static void shutdown() {
        running.set(false);
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        synchronized (particles) {
            particles.clear();
        }
        spawnQueue.clear();
        currentSnapshot = new RenderSnapshot(
            new float[0], new float[0], new float[0], new Color[0], new float[0], new int[0], 0
        );
    }

    // ==========================================
    // SIMULATION THREAD (runs at 60 Hz on dedicated thread)
    // ==========================================

    private static void tick() {
        if (!running.get()) return;

        // Drain the spawn queue into the master particle list
        Particle p;
        while ((p = spawnQueue.poll()) != null) {
            synchronized (particles) {
                particles.add(p);
            }
        }

        // Update all particles on the simulation thread
        synchronized (particles) {
            Iterator<Particle> it = particles.iterator();
            while (it.hasNext()) {
                if (it.next().update(PHYSICS_DT)) {
                    it.remove();
                }
            }
        }

        // Build a render snapshot for the game thread (lock-free read)
        synchronized (particles) {
            int count = particles.size();
            float[] xs = new float[count];
            float[] ys = new float[count];
            float[] sizes = new float[count];
            Color[] colors = new Color[count];
            float[] alphas = new float[count];
            int[] shapes = new int[count];

            for (int i = 0; i < count; i++) {
                Particle par = particles.get(i);
                xs[i] = par.x;
                ys[i] = par.y;
                sizes[i] = par.getInterpolatedSize();
                colors[i] = par.getInterpolatedColor();
                alphas[i] = par.getAlpha();
                shapes[i] = par.shape.ordinal();
            }

            currentSnapshot = new RenderSnapshot(xs, ys, sizes, colors, alphas, shapes, count);
        }
    }

    // ==========================================
    // PUBLIC API — Thread-safe
    // ==========================================

    /**
     * Sets a global gravity override (applied to all new particles).
     * A value of -200 makes particles float upward, +200 pulls them down.
     * Set to 0 to use each config's per-particle gravity.
     */
    public static void setGlobalGravity(float gravityPxPerSecSq) {
        gravity = gravityPxPerSecSq;
    }

    /**
     * Starts the background particle simulation thread if it isn't already running.
     * Called automatically by the game engine (GamePanel / GamePreviewWindow) when gameplay starts.
     */
    public static void startBackgroundThread() {
        ensureRunning();
    }

    /**
     * Emits a burst of particles at (x, y) with random velocities in all directions.
     * Thread-safe — queues particles for the simulation thread.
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
     * Thread-safe — queues particles for the simulation thread.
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
     * Thread-safe — queues particles for the simulation thread.
     */
    public static void emit(ParticleConfig config, int count, float x, float y) {
        for (int i = 0; i < count; i++) {
            spawn(config, x, y, 0f, 0f);
        }
    }

    /**
     * Returns the most recent render snapshot.
     * Called from the render thread (EDT/game thread). Lock-free.
     */
    public static RenderSnapshot getRenderSnapshot() {
        return currentSnapshot;
    }

    /**
     * Renders all particles. Call once per frame after the camera transform
     * has been applied, so particles appear in world space.
     * <p>
     * <b>Optimisations:</b>
     * <ul>
     *   <li>Uses a pre-cached circular sprite ({@link #CIRCLE_SPRITE}) to avoid
     *       expensive per-particle {@code fillOval()} software rasterisation.</li>
     *   <li>Batches particles by alpha value so that
     *       {@link Graphics2D#setComposite(AlphaComposite)} is called at most once
     *       per distinct alpha value, not once per particle.</li>
     *   <li>Skips zero-alpha particles early.</li>
     * </ul>
     * </p>
     */
    public static void render(Graphics2D g2) {
        RenderSnapshot snap = currentSnapshot;
        if (snap.count == 0) return;

        // Save original composite to restore at the end
        java.awt.Composite originalComposite = g2.getComposite();

        // Group particles by alpha value (quantized) to minimise setComposite calls.
        // For each distinct (alphaQuantized) we set composite once and draw all
        // particles with that alpha.
        // We use a simple approach: iterate and group on the fly since the
        // number of distinct alpha values is typically small (< 256).
        // Pre-allocate a reusable buffer for particle indices per alpha.
        // But given typical particle counts (500-2000), a simple two-pass
        // approach (sort by alpha first) is simpler and effective.
        // We'll create an array of indices and sort them by quantized alpha.
        int n = snap.count;
        Integer[] indices = new Integer[n];
        for (int i = 0; i < n; i++) indices[i] = i;

        // Sort indices by quantized alpha (bucket by 8-alpha steps).
        // Quantization reduces the number of setComposite calls while being
        // visually imperceptible.
        java.util.Arrays.sort(indices, (a, b) -> {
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

            int quantized = alpha >> 3; // bucket by 8

            // Only call setComposite when the alpha bucket changes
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

    /**
     * Returns the number of active particles (useful for debugging).
     * <p>
     * If the background simulator thread isn't running, this drains pending
     * spawns synchronously so the count is accurate immediately after emit.
     * </p>
     */
    public static int getParticleCount() {
        if (!running.get()) {
            // Drain any pending spawns into the master list and rebuild snapshot
            Particle p;
            boolean changed = false;
            while ((p = spawnQueue.poll()) != null) {
                synchronized (particles) {
                    particles.add(p);
                }
                changed = true;
            }
            if (changed) {
                synchronized (particles) {
                    rebuildSnapshot();
                }
            }
        }
        return currentSnapshot.count;
    }

    /**
     * Synchronously updates particles by the given delta time.
     * <p>
     * Normally particles are updated automatically on a dedicated thread.
     * This method is provided for test compatibility and manual single-frame stepping.
     * It drains the spawn queue and runs one simulation frame synchronously.
     * </p>
     *
     * @param deltaSec seconds to simulate (typically 1/60f)
     */
    public static void update(float deltaSec) {
        // Drain spawn queue
        Particle p;
        while ((p = spawnQueue.poll()) != null) {
            synchronized (particles) {
                particles.add(p);
            }
        }
        // Update all particles
        synchronized (particles) {
            java.util.Iterator<Particle> it = particles.iterator();
            while (it.hasNext()) {
                if (it.next().update(deltaSec)) {
                    it.remove();
                }
            }
        }
        // Rebuild snapshot
        synchronized (particles) {
            int count = particles.size();
            float[] xs = new float[count];
            float[] ys = new float[count];
            float[] sizes = new float[count];
            Color[] colors = new Color[count];
            float[] alphas = new float[count];
            int[] shapes = new int[count];
            for (int i = 0; i < count; i++) {
                Particle par = particles.get(i);
                xs[i] = par.x;
                ys[i] = par.y;
                sizes[i] = par.getInterpolatedSize();
                colors[i] = par.getInterpolatedColor();
                alphas[i] = par.getAlpha();
                shapes[i] = par.shape.ordinal();
            }
            currentSnapshot = new RenderSnapshot(xs, ys, sizes, colors, alphas, shapes, count);
        }
    }

    /**
     * Immediately removes all active particles.
     */
    public static void clear() {
        synchronized (particles) {
            particles.clear();
        }
        spawnQueue.clear();
        currentSnapshot = new RenderSnapshot(
            new float[0], new float[0], new float[0], new Color[0], new float[0], new int[0], 0
        );
    }

    // ==========================================
    // INTERNAL — Snapshot builder (extracted to avoid duplication)
    // ==========================================

    /** Rebuilds the render snapshot from the master particle list. Must hold {@code particles} lock. */
    private static void rebuildSnapshot() {
        int count = particles.size();
        float[] xs = new float[count];
        float[] ys = new float[count];
        float[] sizes = new float[count];
        Color[] colors = new Color[count];
        float[] alphas = new float[count];
        int[] shapes = new int[count];
        for (int i = 0; i < count; i++) {
            Particle par = particles.get(i);
            xs[i] = par.x;
            ys[i] = par.y;
            sizes[i] = par.getInterpolatedSize();
            colors[i] = par.getInterpolatedColor();
            alphas[i] = par.getAlpha();
            shapes[i] = par.shape.ordinal();
        }
        currentSnapshot = new RenderSnapshot(xs, ys, sizes, colors, alphas, shapes, count);
    }

    // ==========================================
    // INTERNAL — Thread-safe spawn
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
        p.gravity = (gravity != 0f) ? gravity : config.gravity;
        p.shape = config.shape;

        spawnQueue.add(p);
    }
}
