package engine;

import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Draws the scene's objects, on several threads when there are enough of them.
 * <p>
 * <h3>How the threaded path works</h3>
 * The objects arrive sorted by render layer. They are split, in that order, into
 * one consecutive chunk per thread. The calling thread draws the first chunk
 * straight onto the target. Each other chunk is drawn on a pool thread into its
 * own transparent image with the same camera transform, and those images are
 * then drawn onto the target in chunk order. Because each chunk holds only
 * objects that come before the next chunk in layer order, this gives exactly
 * the picture a single thread would draw, and each script's {@code Render}
 * still runs once per frame.
 * </p>
 * <p>
 * Clearing and stacking the chunk images costs a few full-frame copies, so
 * threads pay off when scripts do real drawing work per object (text,
 * antialiased shapes, many sprites); for scenes of very cheap objects one
 * thread can be faster.
 * </p>
 * <p>
 * Rendering happens while the scene lock is held (see
 * {@link EngineContext#getSceneLock()}), so no update runs during a frame.
 * Different objects can draw at the same time on different threads, so code
 * that several scripts share while drawing must be thread-safe (the engine's
 * {@link TextureManager}, {@link SpriteBatcher} and {@link LightSystem} are).
 * </p>
 * <p>
 * <h3>Sprite batching</h3>
 * Around each script's {@code Render}, this thread's {@link SpriteBatcher} is
 * started and then flushed, so quads from {@link ScriptObject#drawQuad} keep
 * their place relative to the script's other drawing.
 * </p>
 * <p>
 * <h3>Thread count</h3>
 * The most threads used defaults to the number of CPU cores, capped at
 * {@value #MAX_DEFAULT_THREADS} (phones and handhelds typically have four fast
 * cores). Whether threads help depends on the device and the scene: they pay
 * off when scripts do real drawing work per object, and cost time when objects
 * are cheap to draw, because the chunk images must be cleared and stacked.
 * </p>
 * <p>
 * <h3>Calibration</h3>
 * So by default the renderer <em>calibrates</em> once, when play starts and
 * when another scene is loaded during play: it draws the scene off screen
 * {@value #CALIBRATION_FRAMES} times with one thread and with the maximum
 * (after {@value #CALIBRATION_WARMUP_FRAMES} warm-up frames each), compares the
 * median times, and keeps the faster. More threads must win by more than
 * {@link #CALIBRATION_MARGIN} to be chosen. Calibration stops early after
 * {@value #CALIBRATION_TIME_LIMIT_MS} ms (warm-up gets at most half of that),
 * though one timed frame each way always runs. After that nothing is measured or
 * re-checked while frames are drawn; a game that wants to calibrate again (say
 * after spawning many objects) calls {@link #recalibrate()}. Calibration runs
 * each script's {@code Render} a few extra times, off screen, at load.
 * </p>
 * <p>
 * {@link #setThreadCount(int)} fixes the count instead and skips calibration
 * (0 or 1 draws on the calling thread only); {@link #setAutoThreads(boolean)}
 * turns calibration back on. Frames with fewer than {@value #PARALLEL_THRESHOLD} objects
 * always use one thread, since splitting costs more than it saves there.
 * </p>
 */
public final class ParallelRenderer {

    /** Upper bound for the default thread count. */
    public static final int MAX_DEFAULT_THREADS = 4;

    /** Objects per frame below which drawing stays on one thread. */
    public static final int PARALLEL_THRESHOLD = 50;

    /** Fewest objects worth giving to a thread of its own. */
    private static final int MIN_OBJECTS_PER_CHUNK = 16;

    private static volatile int threadCount = getDefaultThreadCount();

    /** Untimed frames drawn each way before calibration measures. */
    public static final int CALIBRATION_WARMUP_FRAMES = 2;

    /** Timed frames drawn each way during calibration. */
    public static final int CALIBRATION_FRAMES = 6;

    /** Calibration stops after this long, using the frames timed so far. */
    public static final long CALIBRATION_TIME_LIMIT_MS = 300;

    /** More threads must be faster by more than this share (10%) to be chosen. */
    public static final double CALIBRATION_MARGIN = 0.10;

    /** True when calibration picks between one thread and {@link #threadCount}. */
    private static volatile boolean autoThreads = true;

    /** The thread count picked by the last calibration (1 until one has run). */
    private static volatile int autoThreadCount = 1;

    /** Set only while calibration draws a frame with a given count. */
    private static volatile int forcedThreads = 0;

    private static volatile int calibrationCount = 0;

    /** What play is drawing with, so scene loads and recalibrate() can calibrate. */
    private static volatile Camera playCamera;
    private static volatile Scene calibratedScene;

    private static ExecutorService executor;
    private static int executorThreads = 0;

    /** Reusable chunk images, one per pool thread. */
    private static BufferedImage[] chunkImages = new BufferedImage[0];

    /** Threads used for the most recent frame (1 for single-threaded). */
    private static volatile int lastThreadsUsed = 1;

    private ParallelRenderer() {}

    // ==========================================
    // CONFIGURATION
    // ==========================================

    /** Number of CPU cores, capped at {@value #MAX_DEFAULT_THREADS}. */
    public static int getDefaultThreadCount() {
        return Math.max(1, Math.min(Runtime.getRuntime().availableProcessors(), MAX_DEFAULT_THREADS));
    }

    /** The most render threads a frame may use. */
    public static int getThreadCount() {
        return threadCount;
    }

    /**
     * Fixes the number of render threads and turns automatic choice off.
     * 0 or 1 draws on the calling thread only.
     *
     * @param threads the thread count
     */
    public static void setThreadCount(int threads) {
        threadCount = Math.max(1, threads);
        autoThreads = false;
    }

    /** True when the renderer measures and picks the faster of one thread and several. */
    public static boolean isAutoThreads() {
        return autoThreads;
    }

    /**
     * Turns automatic choice of the thread count on or off. While on, each frame
     * uses either one thread or {@link #getThreadCount()} threads, whichever
     * measured faster.
     *
     * @param enabled true to choose automatically
     */
    public static void setAutoThreads(boolean enabled) {
        autoThreads = enabled;
    }

    /** The thread count picked by the last calibration. */
    public static int getAutoThreadCount() {
        return autoThreadCount;
    }

    /** How many calibrations have run. */
    public static int getCalibrationCount() {
        return calibrationCount;
    }

    /** True when frames may be drawn on more than one thread. */
    public static boolean isParallelEnabled() {
        return threadCount > 1;
    }

    /**
     * Turns threaded rendering on (with the default thread count) or off.
     *
     * @param enabled true for threaded rendering
     */
    public static void setParallelEnabled(boolean enabled) {
        setThreadCount(enabled ? getDefaultThreadCount() : 1);
        if (enabled) setAutoThreads(true);
    }

    /** Threads used for the most recent frame. */
    public static int getLastThreadsUsed() {
        return lastThreadsUsed;
    }

    // ==========================================
    // RENDERING
    // ==========================================

    /**
     * Draws every object in {@code sorted}, in list order.
     *
     * @param g2     the target graphics, with the camera transform already applied
     * @param sorted the objects to draw, already sorted by render layer
     * @param viewW  width of the target in device pixels
     * @param viewH  height of the target in device pixels
     */
    public static void render(Graphics2D g2, List<GameObject> sorted, int viewW, int viewH) {
        if (sorted == null || sorted.isEmpty()) return;

        boolean sized = viewW > 0 && viewH > 0;
        int forced = forcedThreads;
        int requested = forced > 0 ? forced : autoThreads ? autoThreadCount : threadCount;

        int chunks = Math.min(requested, sorted.size() / MIN_OBJECTS_PER_CHUNK);
        if (chunks <= 1 || sorted.size() < PARALLEL_THRESHOLD || !sized) {
            lastThreadsUsed = 1;
            renderObjects(g2, sorted, 0, sorted.size());
        } else {
            lastThreadsUsed = chunks;
            renderChunked(g2, sorted, chunks, viewW, viewH);
        }
    }

    // ==========================================
    // CALIBRATION
    // ==========================================

    /**
     * Picks the thread count from calibration timings: the median of each side,
     * with {@link #CALIBRATION_MARGIN} in favour of one thread.
     *
     * @param singleNanos   frame times with one thread
     * @param threadedNanos frame times with {@code maxThreads}
     * @param maxThreads    the thread count tried against one thread
     * @return 1 or {@code maxThreads}
     */
    public static int chooseThreads(long[] singleNanos, long[] threadedNanos, int maxThreads) {
        if (maxThreads <= 1 || singleNanos.length == 0 || threadedNanos.length == 0) return 1;
        return median(threadedNanos) < median(singleNanos) * (1.0 - CALIBRATION_MARGIN) ? maxThreads : 1;
    }

    /**
     * Calibrates with a caller-supplied frame: draws it a fixed number of times
     * with one thread and with {@link #getThreadCount()} threads, alternating,
     * and keeps the faster. Does nothing when the thread count is fixed.
     *
     * @param drawFrame draws one frame; its argument is the thread count to use
     * @return the thread count frames will now use
     */
    public static synchronized int calibrate(java.util.function.IntConsumer drawFrame) {
        if (!autoThreads) return threadCount;
        calibrationCount++;
        int max = threadCount;
        if (max <= 1) {
            autoThreadCount = 1;
            return 1;
        }
        // Warm-up may use half the time limit; at least one timed pair always runs
        long start = System.nanoTime();
        long warmupDeadline = start + CALIBRATION_TIME_LIMIT_MS * 500_000L;
        long deadline = start + CALIBRATION_TIME_LIMIT_MS * 1_000_000L;
        for (int i = 0; i < CALIBRATION_WARMUP_FRAMES && System.nanoTime() < warmupDeadline; i++) {
            drawFrame.accept(1);
            drawFrame.accept(max);
        }
        long[] single = new long[CALIBRATION_FRAMES];
        long[] threaded = new long[CALIBRATION_FRAMES];
        int n = 0;
        while (n < CALIBRATION_FRAMES && (n == 0 || System.nanoTime() < deadline)) {
            long t0 = System.nanoTime();
            drawFrame.accept(1);
            long t1 = System.nanoTime();
            drawFrame.accept(max);
            long t2 = System.nanoTime();
            single[n] = t1 - t0;
            threaded[n] = t2 - t1;
            n++;
        }
        autoThreadCount = chooseThreads(java.util.Arrays.copyOf(single, n),
                                        java.util.Arrays.copyOf(threaded, n), max);
        return autoThreadCount;
    }

    /**
     * Calibrates for a scene, drawing it off screen at the camera's viewport size.
     *
     * @param scene  the scene about to be played
     * @param camera the camera play draws with
     * @return the thread count frames will now use
     */
    public static int calibrate(Scene scene, Camera camera) {
        if (scene == null || camera == null) return autoThreads ? autoThreadCount : threadCount;
        int w = camera.getViewportWidth(), h = camera.getViewportHeight();
        if (w <= 0 || h <= 0) return autoThreads ? autoThreadCount : threadCount;
        calibratedScene = scene;
        BufferedImage target = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        List<GameObject> flatList = new ArrayList<>();
        try {
            return calibrate(threads -> {
                forcedThreads = threads;
                Graphics2D g = target.createGraphics();
                try {
                    SceneRenderer.renderScene(g, camera, scene, flatList, true, w, h);
                } finally {
                    g.dispose();
                    forcedThreads = 0;
                }
            });
        } finally {
            target.flush();
        }
    }

    /**
     * Called when play starts: remembers the camera and calibrates for the scene.
     *
     * @param camera the camera play draws with
     * @param scene  the scene being played
     */
    public static void playStarted(Camera camera, Scene scene) {
        playCamera = camera;
        calibrate(scene, camera);
    }

    /** Called when play stops: scene loads no longer calibrate. */
    public static void playStopped() {
        playCamera = null;
        calibratedScene = null;
    }

    /**
     * Called when a scene becomes active. During play, calibrates for it once.
     *
     * @param scene the newly active scene
     */
    public static void sceneLoaded(Scene scene) {
        Camera camera = playCamera;
        if (camera != null && scene != null && scene != calibratedScene) {
            calibrate(scene, camera);
        }
    }

    /**
     * Calibrates again for the scene being played. The engine never does this
     * by itself during play; a game may call it, say after spawning many objects.
     *
     * @return the thread count frames will now use
     */
    public static int recalibrate() {
        Camera camera = playCamera;
        Scene scene = EngineContext.getActiveScene();
        if (camera == null || scene == null) return autoThreads ? autoThreadCount : threadCount;
        return calibrate(scene, camera);
    }

    private static long median(long[] samples) {
        long[] sorted = samples.clone();
        java.util.Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    /** Draws objects [from, to) with the given graphics, flushing the batcher after each script. */
    private static void renderObjects(Graphics2D g2, List<GameObject> objects, int from, int to) {
        SpriteBatcher batcher = SpriteBatcher.getInstance();
        for (int i = from; i < to; i++) {
            GameObject obj = objects.get(i);
            List<ScriptObject> scripts = obj.getSortedRenderScripts();
            if (scripts == null || scripts.isEmpty()) continue;
            for (ScriptObject script : scripts) {
                batcher.begin();
                try {
                    script.Render(g2, obj);
                } finally {
                    batcher.flush(g2);
                    batcher.end();
                }
            }
        }
    }

    private static void renderChunked(Graphics2D g2, List<GameObject> sorted, int chunks,
                                      int viewW, int viewH) {
        ExecutorService pool = ensureExecutor(chunks - 1);
        ensureChunkImages(chunks - 1, viewW, viewH);

        AffineTransform worldTransform = g2.getTransform();
        Shape clip = g2.getClip();
        java.awt.RenderingHints hints = (java.awt.RenderingHints) g2.getRenderingHints().clone();
        java.awt.Font font = g2.getFont();

        int size = sorted.size();
        List<Future<?>> futures = new ArrayList<>(chunks);
        for (int c = 1; c < chunks; c++) {
            final int from = (int) ((long) size * c / chunks);
            final int to = (int) ((long) size * (c + 1) / chunks);
            final BufferedImage img = chunkImages[c - 1];
            futures.add(pool.submit(() -> {
                Graphics2D cg = img.createGraphics();
                try {
                    cg.setComposite(AlphaComposite.Clear);
                    cg.fillRect(0, 0, img.getWidth(), img.getHeight());
                    cg.setComposite(AlphaComposite.SrcOver);
                    cg.setRenderingHints(hints);
                    cg.setFont(font);
                    cg.setTransform(worldTransform);
                    if (clip != null) cg.setClip(clip);
                    renderObjects(cg, sorted, from, to);
                } finally {
                    cg.dispose();
                }
            }));
        }

        RuntimeException failure = null;
        try {
            renderObjects(g2, sorted, 0, (int) ((long) size / chunks));
        } catch (RuntimeException e) {
            failure = e;
        }
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException e) {
                if (failure == null) {
                    Throwable cause = e.getCause();
                    failure = cause instanceof RuntimeException
                        ? (RuntimeException) cause : new RuntimeException(cause);
                }
            }
        }

        // Stack the other chunks' images over the first chunk, in device pixels
        AffineTransform saved = g2.getTransform();
        Composite savedComposite = g2.getComposite();
        Shape savedClip = g2.getClip();
        g2.setTransform(new AffineTransform());
        g2.setClip(null);
        g2.setComposite(AlphaComposite.SrcOver);
        for (int c = 0; c < chunks - 1; c++) {
            g2.drawImage(chunkImages[c], 0, 0, null);
        }
        g2.setComposite(savedComposite);
        g2.setTransform(saved);
        g2.setClip(savedClip);

        if (failure != null) throw failure;
    }

    private static synchronized ExecutorService ensureExecutor(int threads) {
        if (executor == null || executorThreads < threads) {
            if (executor != null) executor.shutdown();
            AtomicInteger n = new AtomicInteger();
            executor = Executors.newFixedThreadPool(threads, r -> {
                Thread t = new Thread(r, "RenderThread-" + n.incrementAndGet());
                t.setDaemon(true);
                return t;
            });
            executorThreads = threads;
        }
        return executor;
    }

    private static void ensureChunkImages(int chunks, int w, int h) {
        if (chunkImages.length < chunks) {
            BufferedImage[] grown = new BufferedImage[chunks];
            System.arraycopy(chunkImages, 0, grown, 0, chunkImages.length);
            chunkImages = grown;
        }
        for (int c = 0; c < chunks; c++) {
            BufferedImage img = chunkImages[c];
            if (img == null || img.getWidth() != w || img.getHeight() != h) {
                if (img != null) img.flush();
                chunkImages[c] = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
            }
        }
    }
}
