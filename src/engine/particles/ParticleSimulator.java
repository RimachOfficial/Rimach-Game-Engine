package engine.particles;

import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background simulation thread for the particle system.
 * <p>
 * Uses Structure-of-Arrays (SoA) for all particle data — parallel primitive
 * arrays instead of ArrayList<Particle>. This eliminates per-particle
 * object overhead, garbage collection pressure, and pointer-chasing cache
 * misses. Access patterns are sequential and CPU-cache friendly.
 * </p>
 * Runs at 60 Hz on a dedicated single-threaded executor.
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
    private static ScheduledExecutorService executor = null;
    private static final float PHYSICS_DT = 1f / 60f;
    private static final Random rng = new Random();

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
    }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    public static synchronized void ensureRunning() {
        if (running.get()) return;
        running.set(true);
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ParticleSimulator");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(ParticleSimulator::tick, 0,
            (long) (PHYSICS_DT * 1000), TimeUnit.MILLISECONDS);
    }

    public static void shutdown() {
        running.set(false);
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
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
    public static void setPaused(boolean value) { paused = value; }

    /** True while the particle simulation is paused. */
    public static boolean isPaused() { return paused; }
    public static ParticleSnapshot getCurrentSnapshot() { return currentSnapshot; }
    public static void setCurrentSnapshot(ParticleSnapshot snap) { currentSnapshot = snap; }
    public static Random getRng() { return rng; }

    // ==========================================
    // TICK — Fixed 60 Hz simulation
    // ==========================================

    private static void tick() {
        if (!running.get() || paused) return;

        // Drain spawn queue into SoA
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
        float dt = PHYSICS_DT;
        int writeIdx = 0;
        for (int i = 0; i < particleCount; i++) {
            float life = plife[i] - dt;
            if (life <= 0) continue; // dead particle — skip (compacted later)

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
            writeIdx++;
        }
        particleCount = writeIdx;

        // Build snapshot from compacted arrays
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
        // Drain spawn queue
        float[] spawn;
        while ((spawn = spawnQueue.poll()) != null) {
            int idx = particleCount;
            ensureCapacity(idx + 1);
            px[idx] = spawn[0];
            py[idx] = spawn[1];
            pvx[idx] = spawn[2];
            pvy[idx] = spawn[3];
            plife[idx] = spawn[4];
            pmaxLife[idx] = spawn[4];
            pstartSize[idx] = spawn[5];
            pendSize[idx] = spawn[6];
            pstartColor[idx] = (int) spawn[7];
            pendColor[idx] = (int) spawn[8];
            pfadeOut[idx] = spawn[9] > 0.5f;
            pgravity[idx] = spawn[10];
            pshape[idx] = (int) spawn[11];
            particleCount++;
        }

        float dt = deltaSec;
        int writeIdx = 0;
        for (int i = 0; i < particleCount; i++) {
            float life = plife[i] - dt;
            if (life <= 0) continue;

            plife[i] = life;
            px[i] += pvx[i] * dt;
            py[i] += pvy[i] * dt;
            pvy[i] += pgravity[i] * dt;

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
            writeIdx++;
        }
        particleCount = writeIdx;

        currentSnapshot = buildSnapshot();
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