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
 * one consecutive chunk per thread. Each thread draws its chunk into its own
 * transparent image with the same camera transform, then the images are drawn
 * onto the target one after another. Because chunk 1 holds only objects that
 * come before chunk 2 in layer order, stacking the images gives exactly the
 * picture a single thread would draw, and each script's {@code Render} still
 * runs once per frame.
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
 * Defaults to the number of CPU cores, capped at {@value #MAX_DEFAULT_THREADS}
 * (phones and handhelds typically have four fast cores). Set it with
 * {@link #setThreadCount(int)}; 0 or 1 draws on the calling thread only.
 * Frames with fewer than {@value #PARALLEL_THRESHOLD} objects always use one
 * thread, since splitting costs more than it saves there.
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

    private static ExecutorService executor;
    private static int executorThreads = 0;

    /** Reusable chunk images, one per thread. */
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

    /** The number of render threads in use. */
    public static int getThreadCount() {
        return threadCount;
    }

    /**
     * Sets the number of render threads. 0 or 1 draws on the calling thread only.
     *
     * @param threads the thread count
     */
    public static void setThreadCount(int threads) {
        threadCount = Math.max(1, threads);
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

        int chunks = Math.min(threadCount, sorted.size() / MIN_OBJECTS_PER_CHUNK);
        if (chunks <= 1 || sorted.size() < PARALLEL_THRESHOLD || viewW <= 0 || viewH <= 0) {
            lastThreadsUsed = 1;
            renderObjects(g2, sorted, 0, sorted.size());
            return;
        }

        lastThreadsUsed = chunks;
        renderChunked(g2, sorted, chunks, viewW, viewH);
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
        ExecutorService pool = ensureExecutor(chunks);
        ensureChunkImages(chunks, viewW, viewH);

        AffineTransform worldTransform = g2.getTransform();
        Shape clip = g2.getClip();
        java.awt.RenderingHints hints = (java.awt.RenderingHints) g2.getRenderingHints().clone();
        java.awt.Font font = g2.getFont();

        int size = sorted.size();
        List<Future<?>> futures = new ArrayList<>(chunks);
        for (int c = 0; c < chunks; c++) {
            final int from = (int) ((long) size * c / chunks);
            final int to = (int) ((long) size * (c + 1) / chunks);
            final BufferedImage img = chunkImages[c];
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

        // Stack the chunk images in layer order, in device pixels
        AffineTransform saved = g2.getTransform();
        Composite savedComposite = g2.getComposite();
        Shape savedClip = g2.getClip();
        g2.setTransform(new AffineTransform());
        g2.setClip(null);
        g2.setComposite(AlphaComposite.SrcOver);
        for (int c = 0; c < chunks; c++) {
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
                chunkImages[c] = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            }
        }
    }
}
