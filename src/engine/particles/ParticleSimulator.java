package engine.particles;

import engine.ParticleEmitter;
import engine.ParticleEmitter.Particle;
import engine.ParticleEmitter.RenderSnapshot;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background simulation thread manager for {@link ParticleEmitter}.
 * <p>
 * Runs at 60 Hz on a dedicated single-threaded executor.
 * Drains the spawn queue, updates all particles, and builds a
 * render snapshot for lock-free consumption by the render thread.
 * </p>
 */
public final class ParticleSimulator {

    /** The master particle list. */
    /* package-private */ static final ArrayList<Particle> particles = new ArrayList<>();

    /** Thread-safe spawn queue. */
    /* package-private */ static final ConcurrentLinkedQueue<Particle> spawnQueue = new ConcurrentLinkedQueue<>();

    /** Current render snapshot. */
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

    private ParticleSimulator() {}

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
        synchronized (particles) { particles.clear(); }
        spawnQueue.clear();
        currentSnapshot = new RenderSnapshot(
            new float[0], new float[0], new float[0], new Color[0], new float[0], new int[0], 0
        );
    }

    public static boolean isRunning() { return running.get(); }

    public static RenderSnapshot getCurrentSnapshot() { return currentSnapshot; }

    public static void setCurrentSnapshot(RenderSnapshot snap) { currentSnapshot = snap; }

    public static Random getRng() { return rng; }

    private static void tick() {
        if (!running.get()) return;
        Particle p;
        while ((p = spawnQueue.poll()) != null) {
            synchronized (particles) { particles.add(p); }
        }
        synchronized (particles) {
            Iterator<Particle> it = particles.iterator();
            while (it.hasNext()) { if (it.next().update(PHYSICS_DT)) it.remove(); }
        }
        synchronized (particles) {
            currentSnapshot = buildSnapshot(particles);
        }
    }

    public static RenderSnapshot buildSnapshot(ArrayList<Particle> source) {
        int count = source.size();
        float[] xs = new float[count];
        float[] ys = new float[count];
        float[] sizes = new float[count];
        Color[] colors = new Color[count];
        float[] alphas = new float[count];
        int[] shapes = new int[count];
        for (int i = 0; i < count; i++) {
            Particle par = source.get(i);
            xs[i] = par.x;
            ys[i] = par.y;
            sizes[i] = par.getInterpolatedSize();
            colors[i] = par.getInterpolatedColor();
            alphas[i] = par.getAlpha();
            shapes[i] = par.shape.ordinal();
        }
        return new RenderSnapshot(xs, ys, sizes, colors, alphas, shapes, count);
    }

    public static void updateSync(float deltaSec) {
        Particle p;
        while ((p = spawnQueue.poll()) != null) {
            synchronized (particles) { particles.add(p); }
        }
        synchronized (particles) {
            Iterator<Particle> it = particles.iterator();
            while (it.hasNext()) { if (it.next().update(deltaSec)) it.remove(); }
        }
        synchronized (particles) { currentSnapshot = buildSnapshot(particles); }
    }

    public static void clearAll() {
        synchronized (particles) { particles.clear(); }
        spawnQueue.clear();
        currentSnapshot = new RenderSnapshot(
            new float[0], new float[0], new float[0], new Color[0], new float[0], new int[0], 0
        );
    }
}
