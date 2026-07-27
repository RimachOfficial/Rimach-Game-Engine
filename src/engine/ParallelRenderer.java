package engine;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;

/**
 * Batched renderer that collects active, camera-visible objects, sorts them
 * by render layer, and renders them sequentially with a single {@link Graphics2D}.
 * <p>
 * <h3>Sprite Batcher</h3>
 * Before rendering, the global {@link SpriteBatcher} is started ({@link SpriteBatcher#begin()}).
 * Scripts that implement {@link ScriptObject#Render(Graphics2D, GameObject)} can push quads
 * to the batcher via {@link ScriptObject#drawQuad(Graphics2D, java.awt.image.BufferedImage, int, int, int, int, int, int, int, int)}
 * instead of calling {@code g2.drawImage} directly. After all scripts have rendered,
 * the batcher is flushed to {@code g2}, consolidating draw calls.
 * </p>
 *
 * <p>
 * <h3>Strip Image Pool</h3>
 * The parallel path reuses a pool of off-screen {@link BufferedImage} strips to avoid
 * per-frame allocation. The pool is lazily populated and grows only up to a maximum
 * size ({@value #POOL_MAX_SIZE}). Strips are cleared and reused across frames.
 * </p>
 *
 * <p>
 * <h3>Configurable Disable</h3>
 * The parallel renderer can be disabled via {@link #setParallelEnabled(boolean)} (default: disabled).
 * When disabled, all frames use the single-threaded batched path, which is faster for
 * most 2D scenes. Enable only for scenes with >200 objects doing expensive per-frame drawing.
 * </p>
 *
 * <p>Usage (unchanged API):
 * <pre>{@code
 * ParallelRenderer.render(g2, flatList, viewWidth, viewHeight);
 * }</pre>
 * </p>
 */
public final class ParallelRenderer {

    /** Threshold above which the parallel path may be used (opt-in). Lowered from 200 to 50. */
    private static final int PARALLEL_THRESHOLD = 50;

    /** Minimum viewport height for parallel stripping. Lowered from 64 to 48. */
    private static final int MIN_STRIP_HEIGHT = 48;

    /** Maximum strips (initialized lazily from CPU count). */
    private static int MAX_STRIPS = 4; // will be recalculated on first parallel render

    /** Minimum objects per strip before falling back to sequential. */
    private static final int MIN_OBJECTS_FOR_PARALLEL = 50;

    /** Maximum size of the strip image pool. Hard-coded constant for array init. */
    private static final int POOL_MAX_SIZE = 4;

    private static final ForkJoinPool pool = ForkJoinPool.commonPool();

    /** Whether the parallel path is enabled. Default: disabled. */
    private static volatile boolean parallelEnabled = false;

    /** Pool of reusable strip images. Indexed by strip index. */
    private static final BufferedImage[] stripImagePool = new BufferedImage[POOL_MAX_SIZE];

    /** Track which pool slots are valid (have been populated with the correct size). */
    private static int poolViewW = 0;
    private static int poolStripH = 0;

    /** Logger flag — only log parallel usage once. */
    private static boolean loggedParallel = false;

    private ParallelRenderer() {}

    /**
     * Renders all camera-visible objects in {@code flatList} to {@code g2}.
     * <p>
     * The camera transform should already be applied to {@code g2} before calling
     * (e.g. via {@link Camera#applyTransform(Graphics2D)}). Objects outside
     * {@link Camera#getViewBounds()} are culled early.
     * </p>
     * <p>
     * The {@link SpriteBatcher} is started before rendering and flushed after all
     * scripts have rendered. Single-threaded scripts that call {@code g2.drawImage}
     * directly work as before (they draw immediately); scripts that use
     * {@link ScriptObject#drawQuad} will be batched.
     * </p>
     *
     * @param g2       the target graphics context (camera transform already applied)
     * @param flatList flat list of all GameObjects to render
     * @param viewW    viewport width in pixels (unscaled)
     * @param viewH    viewport height in pixels (unscaled)
     */
    public static void render(Graphics2D g2, List<GameObject> flatList, int viewW, int viewH) {
        if (flatList == null || flatList.isEmpty()) return;

        // --- Step 1: Filter active, visible objects ---
        Rectangle viewBounds = null;
        Camera cam = Camera.getCurrent();
        if (cam != null) {
            viewBounds = cam.getViewBounds();
        }

        // Collect active objects, culling those outside the camera view.
        List<GameObject> visible = new ArrayList<>(Math.min(flatList.size(), 256));
        for (GameObject obj : flatList) {
            if (!obj.isActive()) continue;
            if (viewBounds != null && !isVisible(obj, viewBounds)) continue;
            visible.add(obj);
        }

        if (visible.isEmpty()) return;

        // --- Step 2: Sort by render layer (stable sort preserves insertion order) ---
        visible.sort(Comparator.comparingInt(GameObject::getRenderLayer));

        // --- Step 3: Start the SpriteBatcher ---
        SpriteBatcher batcher = SpriteBatcher.getInstance();
        batcher.begin();

        // --- Step 4: Decide path ---
        boolean useParallel = parallelEnabled
            && visible.size() > PARALLEL_THRESHOLD
            && viewH >= MIN_STRIP_HEIGHT;

        if (useParallel) {
            if (!loggedParallel) {
                System.out.println("[ParallelRenderer] Parallel path active ("
                    + visible.size() + " objects, " + viewW + "x" + viewH + ") "
                    + "-- use setParallelEnabled(false) to disable.");
                loggedParallel = true;
            }
            renderParallel(g2, visible, viewW, viewH, batcher);
        } else {
            renderSequential(g2, visible);
        }

        // --- Step 5: Flush batcher (all batched quads drawn now) ---
        batcher.flush(g2);
    }

    // ==========================================
    // VIEWPORT CULLING
    // ==========================================

    /**
     * Approximate viewport culling test.
     * <p>
     * Checks whether the object's world-space position (x, y) falls within the
     * camera's visible rectangle, expanded by a small margin to avoid popping
     * at edges.
     * </p>
     *
     * @param obj        the GameObject to test
     * @param viewBounds the camera's visible rectangle in world space
     * @return true if the object overlaps the view (or is close to it)
     */
    private static boolean isVisible(GameObject obj, Rectangle viewBounds) {
        int ox = obj.getGameObject_XPos();
        int oy = obj.getGameObject_YPos();
        // Expand the bounds slightly to prevent objects from popping at edges.
        return ox >= viewBounds.x - 64
            && ox <= viewBounds.x + viewBounds.width + 64
            && oy >= viewBounds.y - 64
            && oy <= viewBounds.y + viewBounds.height + 64;
    }

    // ==========================================
    // SEQUENTIAL BATCHED PATH (default, recommended)
    // ==========================================

    /**
     * Single-threaded batched rendering.
     * Objects are already sorted by render layer; we simply iterate and render
     * each script with the single Graphics2D (camera transform already applied).
     * <p>
     * The {@link SpriteBatcher} is active during this call; scripts that use
     * {@link ScriptObject#drawQuad} will queue quads for later flushing.
     * </p>
     */
    private static void renderSequential(Graphics2D g2, List<GameObject> visible) {
        for (GameObject obj : visible) {
            List<ScriptObject> scripts = obj.getGameObjectScripts();
            if (scripts != null) {
                for (ScriptObject script : scripts) {
                    script.Render(g2, obj);
                }
            }
        }
    }

    // ==========================================
    // PARALLEL PATH (opt-in for large scenes with heavy draw)
    // ==========================================

    /**
     * Parallel rendering path for scenes with many objects doing expensive
     * per-frame drawing. Splits the viewport into horizontal strips and
     * renders each strip to a pooled off-screen image via ForkJoin workers.
     * <p>
     * <b>Memory note:</b> Strip images are reused from a pool to avoid
     * per-frame allocation. The pool is lazily populated as needed.
     * </p>
     */
    private static void renderParallel(Graphics2D g2, List<GameObject> visible,
                                        int viewW, int viewH, SpriteBatcher batcher) {
        // Recalculate MAX_STRIPS based on CPU count on first use (not a compile-time constant)
        if (MAX_STRIPS == 4 && Runtime.getRuntime().availableProcessors() > 1) {
            MAX_STRIPS = Math.min(4, Runtime.getRuntime().availableProcessors() * 2);
        }
        int numStrips = Math.min(MAX_STRIPS, Math.max(1, viewH / MIN_STRIP_HEIGHT));
        int stripH = viewH / numStrips;

        // Ensure pool is populated for this view size
        ensurePoolSize(viewW, stripH);

        // Assign objects to strips based on their world Y position
        @SuppressWarnings("unchecked")
        List<GameObject>[] stripObjects = (List<GameObject>[]) new List<?>[numStrips];
        for (int i = 0; i < numStrips; i++) {
            stripObjects[i] = new ArrayList<>();
        }

        int stripY0 = 0;
        for (int stripIdx = 0; stripIdx < numStrips; stripIdx++) {
            int stripY1 = (stripIdx == numStrips - 1) ? viewH : stripY0 + stripH;
            int sY0 = stripY0;
            int sY1 = stripY1;
            stripY0 = sY1;

            for (GameObject obj : visible) {
                int objWorldY = obj.getGameObject_YPos();
                if (objWorldY >= sY0 && objWorldY < sY1) {
                    stripObjects[stripIdx].add(obj);
                }
            }
        }

        // Render each strip — use pool images if available, otherwise clip directly
        List<StripTask> tasks = new ArrayList<>();
        for (int i = 0; i < numStrips; i++) {
            if (stripObjects[i].size() < MIN_OBJECTS_FOR_PARALLEL
                    || i >= POOL_MAX_SIZE
                    || stripImagePool[i] == null) {
                // Too few objects or no pool image — render directly with clipping
                Rectangle prevClip = g2.getClipBounds();
                int sY0 = i * stripH;
                int sY1 = (i == numStrips - 1) ? viewH : sY0 + stripH;
                g2.setClip(0, sY0, viewW, sY1 - sY0);
                renderSequential(g2, stripObjects[i]);
                if (prevClip != null) {
                    g2.setClip(prevClip);
                } else {
                    g2.setClip(0, 0, viewW, viewH);
                }
            } else {
                StripTask task = new StripTask(stripObjects[i], stripImagePool[i], i * stripH);
                tasks.add(task);
            }
        }

        // ForkJoin strip tasks
        if (!tasks.isEmpty()) {
            pool.invoke(new RenderAllTask(tasks.toArray(new StripTask[0])));
        }

        // Composite strip results onto main Graphics2D
        for (int i = 0; i < numStrips; i++) {
            if (stripImagePool[i] != null) {
                g2.drawImage(stripImagePool[i], 0, i * stripH, null);
            }
        }
    }

    // ==========================================
    // STRIP IMAGE POOL
    // ==========================================

    /**
     * Ensures the strip image pool is populated for the given view dimensions.
     * If the dimensions have changed, existing pool images are recreated.
     */
    private static void ensurePoolSize(int viewW, int stripH) {
        if (viewW == poolViewW && stripH == poolStripH) {
            return; // pool already valid
        }
        // Dimensions changed: recreate pool
        for (int i = 0; i < POOL_MAX_SIZE; i++) {
            if (stripImagePool[i] != null) {
                stripImagePool[i].flush();
            }
            stripImagePool[i] = new BufferedImage(viewW, stripH, BufferedImage.TYPE_INT_ARGB);
        }
        poolViewW = viewW;
        poolStripH = stripH;

        System.out.println("[ParallelRenderer] Strip pool allocated: "
            + POOL_MAX_SIZE + " images at " + viewW + "x" + stripH);
    }

    // ==========================================
    // PUBLIC CONFIGURATION
    // ==========================================

    /**
     * Returns whether the parallel rendering path is enabled.
     * Default is {@code false} (sequential batched path used by default).
     *
     * @return true if parallel rendering is allowed for large scenes
     */
    public static boolean isParallelEnabled() {
        return parallelEnabled;
    }

    /**
     * Enables or disables the parallel rendering path.
     * <p>
     * When disabled (default), all frames render sequentially with the
     * {@link SpriteBatcher}. The sequential path is faster for most 2D scenes
     * and does not allocate off-screen buffers. Enable only for scenes with
     * more than {@value #PARALLEL_THRESHOLD} objects that do expensive
     * per-frame drawing.
     * </p>
     *
     * @param enabled true to allow parallel rendering for large scenes
     */
    public static void setParallelEnabled(boolean enabled) {
        parallelEnabled = enabled;
        if (enabled) {
            System.out.println("[ParallelRenderer] Parallel rendering enabled (threshold: "
                + PARALLEL_THRESHOLD + " objects, " + MIN_STRIP_HEIGHT + "px min strip height).");
        } else {
            System.out.println("[ParallelRenderer] Parallel rendering disabled"
                + " -- using sequential batched path.");
        }
        loggedParallel = false; // allow re-logging if re-enabled
    }

    // ==========================================
    // STRIP RENDER TASK (pool-backed)
    // ==========================================

    private static final class StripTask extends RecursiveAction {
        private static final long serialVersionUID = 1L;

        private final transient List<GameObject> objects;
        private final transient BufferedImage targetImage;
        private final int stripTop;

        StripTask(List<GameObject> objects, BufferedImage targetImage, int stripTop) {
            this.objects = objects;
            this.targetImage = targetImage;
            this.stripTop = stripTop;
        }

        @Override
        protected void compute() {
            if (objects.isEmpty() || targetImage == null) return;

            Graphics2D g2 = targetImage.createGraphics();
            try {
                // Clear the strip to transparent
                g2.setBackground(new java.awt.Color(0, 0, 0, 0));
                g2.clearRect(0, 0, targetImage.getWidth(), targetImage.getHeight());

                // Offset so world coordinates align with the viewport
                g2.translate(0, -stripTop);

                // Render each object. In this parallel path, the SpriteBatcher is
                // not used (it is not thread-safe). Scripts render directly.
                for (GameObject obj : objects) {
                    List<ScriptObject> scripts = obj.getGameObjectScripts();
                    if (scripts != null) {
                        for (ScriptObject script : scripts) {
                            script.Render(g2, obj);
                        }
                    }
                }
            } finally {
                g2.dispose();
            }
        }
    }

    // ==========================================
    // TOP-LEVEL RECURSIVE ACTION
    // ==========================================

    private static final class RenderAllTask extends RecursiveAction {
        private static final long serialVersionUID = 1L;

        private final transient StripTask[] tasks;
        private final int start;
        private final int end;

        RenderAllTask(StripTask[] tasks) {
            this(tasks, 0, tasks.length);
        }

        private RenderAllTask(StripTask[] tasks, int start, int end) {
            this.tasks = tasks;
            this.start = start;
            this.end = end;
        }

        @Override
        protected void compute() {
            int count = end - start;
            if (count <= 2) {
                for (int i = start; i < end; i++) {
                    tasks[i].fork();
                }
                for (int i = start; i < end; i++) {
                    tasks[i].join();
                }
            } else {
                int mid = start + count / 2;
                RenderAllTask left  = new RenderAllTask(tasks, start, mid);
                RenderAllTask right = new RenderAllTask(tasks, mid, end);
                invokeAll(left, right);
            }
        }
    }
}