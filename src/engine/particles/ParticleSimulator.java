package engine.particles;

import java.awt.Rectangle;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import engine.timing.FramePacer;
import engine.timing.ParkNanosPacer;

/**
 * Background simulation thread for the particle system.
 * <p>
 * Uses Structure-of-Arrays (SoA) for all particle data — parallel primitive
 * arrays instead of ArrayList<Particle>. This eliminates per-particle
 * object overhead, garbage collection pressure, and pointer-chasing cache
 * misses. Access patterns are sequential and CPU-cache friendly.
 * </p>
 * <h3>When it runs</h3>
 * The simulation thread ticks at 60 Hz only while there is work: particles
 * waiting to spawn, or live particles that are inside the view. Otherwise it
 * waits on a condition and uses no CPU. Emitting, moving the view
 * ({@link #setViewBounds}) and resuming ({@link #setPaused}) wake it.
 * Particles that are all outside the view keep their state until the view
 * reaches them again.
 */
public final class ParticleSimulator {

    // ==========================================
    // STRUCTURE-OF-ARRAYS — all particle state
    // ==========================================

    private static float[] px = new float[256];
    private static float[] py = new float[256];
    private static float[] pvx = new float[256];
    private static float[] pvy = new float[256];
    private static float[] plife = new float[256];
    private static float[] pmaxLife = new float[256];
    private static float[] pstartSize = new float[256];
    private static float[] pendSize = new float[256];
    private static int[] pstartColor = new int[256];
    private static int[] pendColor = new int[256];
    private static boolean[] pfadeOut = new boolean[256];
    private static float[] pgravity = new float[256];
    private static int[] pshape = new int[256];
    private static int particleCount = 0;

    /** Spawn queue: each entry is a float[12] with spawn parameters. */
    private static final ConcurrentLinkedQueue<float[]> spawnQueue = new ConcurrentLinkedQueue<>();

    /** Current render snapshot. */
    private static volatile ParticleSnapshot currentSnapshot = new ParticleSnapshot(
        new float[0], new float[0], new float[0], new int[0], new float[0], new int[0], 0
    );

    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static Thread worker = null;
    private static final float PHYSICS_DT = 1f / 60f;
    private static final long PHYSICS_DT_NANOS = 1_000_000_000L / 60;
    private static final Random rng = new Random();

    /** Guards the wake-up condition below. */
    private static final ReentrantLock workLock = new ReentrantLock();
    /** Signalled when work may have appeared (a spawn, a view change, a resume). */
    private static final Condition workAvailable = workLock.newCondition();

    /** True while the thread is in its ticking phase; false while it waits. */
    private static volatile boolean ticking = false;
    /** Number of simulation steps run by the thread (for diagnostics and tests). */
    private static volatile long tickCount = 0;

    /** Extra room around the view, in pixels, so particles near the edge keep moving. */
    private static final float VIEW_MARGIN = 64f;
    /** The view in world space; {@code hasView == false} means "everything is visible". */
    private static boolean hasView = false;
    private static float viewX, viewY, viewW, viewH;

    /** Bounding box of the live particles, updated by each step. */
    private static float minX, minY, maxX, maxY;

    private ParticleSimulator() {}

    // ==========================================
    // ARRAY MANAGEMENT
    // ==========================================

    private static void ensureCapacity(int needed) {
        if (px.length >= needed) return;
        int newLen = Math.max(needed * 2, 256);
        px = Arrays.copyOf(px, newLen);
        py = Arrays.copyOf(py, newLen);
        pvx = Arrays.copyOf(pvx, newLen);
        pvy = Arrays.copyOf(pvy, newLen);
        plife = Arrays.copyOf(plife, newLen);
        pmaxLife = Arrays.copyOf(pmaxLife, newLen);
        pstartSize = Arrays.copyOf(pstartSize, newLen);
        pendSize = Arrays.copyOf(pendSize, newLen);
        pstartColor = Arrays.copyOf(pstartColor, newLen);
        pendColor = Arrays.copyOf(pendColor, newLen);
        pfadeOut = Arrays.copyOf(pfadeOut, newLen);
        pgravity = Arrays.copyOf(pgravity, newLen);
        pshape = Arrays.copyOf(pshape, newLen);
    }

    /**
     * Adds a new particle to the SoA storage. Called from game thread via spawn queue.
     */
    public static void addParticle(float x, float y, float vx, float vy,
                                    float life, float startSize, float endSize,
                                    int startColor, int endColor, boolean fadeOut,
                                    float gravity, int shapeOrdinal) {
        spawnQueue.add(new float[]{
            x, y, vx, vy, life, startSize, endSize,
            startColor, endColor, fadeOut ? 1f : 0f,
            gravity, shapeOrdinal
        });
        // The thread clears 'ticking' before it checks for work, so a spawn
        // seen while it is still ticking is picked up without a signal.
        if (!ticking) signalWork();
    }

    private static void signalWork() {
        workLock.lock();
        try {
            workAvailable.signalAll();
        } finally {
            workLock.unlock();
        }
    }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    /** Starts the simulation thread if it isn't running. It waits until there is work. */
    public static synchronized void ensureRunning() {
        if (running.get()) return;
        running.set(true);
        worker = new Thread(ParticleSimulator::runWorker, "ParticleSimulator");
        worker.setDaemon(true);
        worker.start();
    }

    /** Stops the simulation thread and clears every particle. */
    public static synchronized void shutdown() {
        running.set(false);
        Thread t = worker;
        worker = null;
        if (t != null) {
            signalWork();
            t.interrupt();
            try {
                t.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        ticking = false;
        tickCount = 0;
        synchronized (ParticleSimulator.class) {
            particleCount = 0;
        }
        spawnQueue.clear();
        currentSnapshot = new ParticleSnapshot(
            new float[0], new float[0], new float[0], new int[0], new float[0], new int[0], 0
        );
        px = new float[256];
        py = new float[256];
        pvx = new float[256];
        pvy = new float[256];
        plife = new float[256];
        pmaxLife = new float[256];
        pstartSize = new float[256];
        pendSize = new float[256];
        pstartColor = new int[256];
        pendColor = new int[256];
        pfadeOut = new boolean[256];
        pgravity = new float[256];
        pshape = new int[256];
    }

    public static boolean isRunning() { return running.get(); }

    /** While paused, particles keep their positions and lifetimes. */
    private static volatile boolean paused = false;

    /** Pauses or resumes the particle simulation. */
    public static void setPaused(boolean value) {
        paused = value;
        if (!value) signalWork();
    }

    /** True while the thread is simulating; false while it waits for work. */
    public static boolean isTicking() { return ticking; }

    /** Number of simulation steps the thread has run since it started. */
    public static long getTickCount() { return tickCount; }

    /**
     * Sets the visible area in world space. Particles outside it (plus a small
     * margin) are not simulated. Does nothing if the area hasn't changed, so it
     * is cheap to call every rendered frame.
     *
     * @param bounds the view, or {@code null} to treat everything as visible
     */
    public static void setViewBounds(Rectangle bounds) {
        if (bounds == null) {
            setView(false, 0, 0, 0, 0);
        } else {
            setView(true, bounds.x, bounds.y, bounds.width, bounds.height);
        }
    }

    /** Same as {@link #setViewBounds(Rectangle)} without allocating. */
    public static void setView(float x, float y, float w, float h) {
        setView(true, x, y, w, h);
    }

    private static void setView(boolean has, float x, float y, float w, float h) {
        workLock.lock();
        try {
            if (has == hasView && x == viewX && y == viewY && w == viewW && h == viewH) return;
            hasView = has;
            viewX = x;
            viewY = y;
            viewW = w;
            viewH = h;
            workAvailable.signalAll();
        } finally {
            workLock.unlock();
        }
    }

    /** True while the particle simulation is paused. */
    public static boolean isPaused() { return paused; }
    public static ParticleSnapshot getCurrentSnapshot() { return currentSnapshot; }
    public static void setCurrentSnapshot(ParticleSnapshot snap) { currentSnapshot = snap; }
    public static Random getRng() { return rng; }

    // ==========================================
    // WORKER — ticks at 60 Hz only while there is work
    // ==========================================

    private static void runWorker() {
        FramePacer pacer = new ParkNanosPacer();
        while (running.get()) {
            workLock.lock();
            try {
                ticking = false;
                while (running.get() && !hasWork()) {
                    workAvailable.await();
                }
            } catch (InterruptedException e) {
                break;
            } finally {
                workLock.unlock();
            }
            if (!running.get()) break;

            ticking = true;
            long stepStart = System.nanoTime();
            step(PHYSICS_DT);
            tickCount++;
            pacer.awaitNextFrame(stepStart, PHYSICS_DT_NANOS);
            if (Thread.currentThread().isInterrupted()) break;
        }
        ticking = false;
    }

    /** True when a step would change something the player can see. */
    private static boolean hasWork() {
        if (paused) return false;
        if (!spawnQueue.isEmpty()) return true;
        if (particleCount == 0) return false;
        if (!hasView) return true;
        return maxX >= viewX - VIEW_MARGIN && minX <= viewX + viewW + VIEW_MARGIN
            && maxY >= viewY - VIEW_MARGIN && minY <= viewY + viewH + VIEW_MARGIN;
    }

    /** Adds queued spawns, moves every particle by {@code dt}, and publishes a snapshot. */
    private static void step(float dt) {
        float[] spawn;
        while ((spawn = spawnQueue.poll()) != null) {
            int idx = particleCount;
            ensureCapacity(idx + 1);
            px[idx] = spawn[0];
            py[idx] = spawn[1];
            pvx[idx] = spawn[2];
            pvy[idx] = spawn[3];
            plife[idx] = spawn[4];
            pmaxLife[idx] = spawn[4]; // maxLife = initial life
            pstartSize[idx] = spawn[5];
            pendSize[idx] = spawn[6];
            pstartColor[idx] = (int) spawn[7];
            pendColor[idx] = (int) spawn[8];
            pfadeOut[idx] = spawn[9] > 0.5f;
            pgravity[idx] = spawn[10];
            pshape[idx] = (int) spawn[11];
            particleCount++;
        }

        // Update all particles in-place (sequential memory access)
        float loX = Float.MAX_VALUE, loY = Float.MAX_VALUE;
        float hiX = -Float.MAX_VALUE, hiY = -Float.MAX_VALUE;
        int writeIdx = 0;
        for (int i = 0; i < particleCount; i++) {
            float life = plife[i] - dt;
            if (life <= 0) continue; // dead particle — skip (compacted below)

            plife[i] = life;
            px[i] += pvx[i] * dt;
            py[i] += pvy[i] * dt;
            pvy[i] += pgravity[i] * dt;

            // Compact: if writeIdx < i, copy this live particle forward
            if (writeIdx < i) {
                px[writeIdx] = px[i];
                py[writeIdx] = py[i];
                pvx[writeIdx] = pvx[i];
                pvy[writeIdx] = pvy[i];
                plife[writeIdx] = plife[i];
                pmaxLife[writeIdx] = pmaxLife[i];
                pstartSize[writeIdx] = pstartSize[i];
                pendSize[writeIdx] = pendSize[i];
                pstartColor[writeIdx] = pstartColor[i];
                pendColor[writeIdx] = pendColor[i];
                pfadeOut[writeIdx] = pfadeOut[i];
                pgravity[writeIdx] = pgravity[i];
                pshape[writeIdx] = pshape[i];
            }
            float r = Math.max(pstartSize[writeIdx], pendSize[writeIdx]);
            loX = Math.min(loX, px[writeIdx] - r);
            hiX = Math.max(hiX, px[writeIdx] + r);
            loY = Math.min(loY, py[writeIdx] - r);
            hiY = Math.max(hiY, py[writeIdx] + r);
            writeIdx++;
        }
        particleCount = writeIdx;
        minX = loX;
        minY = loY;
        maxX = hiX;
        maxY = hiY;

        currentSnapshot = buildSnapshot();
    }

    /**
     * Builds a ParticleSnapshot from the current SoA data.
     * Uses direct field access — no objects, no allocation overhead.
     */
    public static ParticleSnapshot buildSnapshot() {
        int count = particleCount;
        if (count == 0) {
            return new ParticleSnapshot(
                new float[0], new float[0], new float[0], new int[0], new float[0], new int[0], 0
            );
        }

        float[] xs = new float[count];
        float[] ys = new float[count];
        float[] sizes = new float[count];
        int[] colors = new int[count];
        float[] alphas = new float[count];
        int[] shapes = new int[count];

        for (int i = 0; i < count; i++) {
            xs[i] = px[i];
            ys[i] = py[i];

            // Interpolated size
            float t = 1f - (plife[i] / pmaxLife[i]);
            sizes[i] = pstartSize[i] + (pendSize[i] - pstartSize[i]) * t;

            // Packed color
            int sa = (pstartColor[i] >> 24) & 0xFF;
            int sr = (pstartColor[i] >> 16) & 0xFF;
            int sg = (pstartColor[i] >> 8) & 0xFF;
            int sb = pstartColor[i] & 0xFF;
            int ea = (pendColor[i] >> 24) & 0xFF;
            int er = (pendColor[i] >> 16) & 0xFF;
            int eg = (pendColor[i] >> 8) & 0xFF;
            int eb = pendColor[i] & 0xFF;
            int r = Math.round(sr + (er - sr) * t);
            int g = Math.round(sg + (eg - sg) * t);
            int b = Math.round(sb + (eb - sb) * t);
            int a = Math.round(sa + (ea - sa) * t);
            colors[i] = (a << 24) | (r << 16) | (g << 8) | b;

            // Alpha
            float alpha = 1f;
            if (pfadeOut[i]) {
                alpha = 1f - t;
                if (alpha < 0f) alpha = 0f;
                if (alpha > 1f) alpha = 1f;
            }
            alphas[i] = alpha;

            shapes[i] = pshape[i];
        }

        return new ParticleSnapshot(xs, ys, sizes, colors, alphas, shapes, count);
    }

    /**
     * Synchronous update (used by tests and non-background mode).
     */
    public static void updateSync(float deltaSec) {
        step(deltaSec);
    }

    public static void clearAll() {
        synchronized (ParticleSimulator.class) {
            particleCount = 0;
        }
        spawnQueue.clear();
        currentSnapshot = new ParticleSnapshot(
            new float[0], new float[0], new float[0], new int[0], new float[0], new int[0], 0
        );
    }

    /** Returns current particle count for testing/debug. */
    public static int getParticleCount() { return particleCount; }
}