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
 * The old strip-based parallel renderer has been replaced because:
 * <ul>
 *   <li>Per-strip {@link BufferedImage} allocation caused high GC pressure.</li>
 *   <li>Scanning all objects per strip (O(N × M)) offset the parallel gain.</li>
 *   <li>For typical 2D scenes, single-threaded batching is faster.</li>
 * </ul>
 * A parallel path remains available as an opt-in for scenes with >200 objects
 * that do expensive per-frame drawing (procedural geometry, large tilemaps, etc.).
 * </p>
 *
 * <p>Usage (unchanged API):
 * <pre>{@code
 * ParallelRenderer.render(g2, flatList, viewWidth, viewHeight);
 * }</pre>
 * </p>
 */
public final class ParallelRenderer {

    /** Threshold above which the parallel path may be used (opt-in). */
    private static final int PARALLEL_THRESHOLD = 200;

    /** Minimum viewport height for parallel stripping. */
    private static final int MIN_STRIP_HEIGHT = 64;

    /** Maximum strips (capped to avoid overhead). */
    private static final int MAX_STRIPS = 4;

    /** Minimum objects per strip before falling back to sequential. */
    private static final int MIN_OBJECTS_FOR_PARALLEL = 50;

    private static final ForkJoinPool pool = ForkJoinPool.commonPool();

    private ParallelRenderer() {}

    /**
     * Renders all camera-visible objects in {@code flatList} to {@code g2}.
     * <p>
     * The camera transform should already be applied to {@code g2} before calling
     * (e.g. via {@link Camera#applyTransform(Graphics2D)}). Objects outside
     * {@link Camera#getViewBounds()} are culled early.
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
        // Estimate capacity to reduce resizing.
        List<GameObject> visible = new ArrayList<>(Math.min(flatList.size(), 256));
        for (GameObject obj : flatList) {
            if (!obj.isActive()) continue;
            if (viewBounds != null && !isVisible(obj, viewBounds)) continue;
            visible.add(obj);
        }

        if (visible.isEmpty()) return;

        // --- Step 2: Sort by render layer (stable sort preserves insertion order) ---
        visible.sort(Comparator.comparingInt(GameObject::getRenderLayer));

        // --- Step 3: Decide path ---
        // For scenes with many objects doing expensive drawing, use the parallel path.
        // Otherwise, the single-threaded batched path is faster.
        if (visible.size() > PARALLEL_THRESHOLD && viewH >= MIN_STRIP_HEIGHT) {
            renderParallel(g2, visible, viewW, viewH);
        } else {
            renderSequential(g2, visible);
        }
    }

    // ==========================================
    // VIEWPORT CULLING
    // ==========================================

    /**
     * Approximate viewport culling test.
     * <p>
     * Checks whether the object's world-space position (x, y) falls within the
     * camera's visible rectangle, expanded by a small margin to avoid popping
     * at edges. A full bounding-box test is not used because the engine does not
     * expose object dimensions universally. If a component needs precise culling,
     * it can perform its own check using {@link Camera#getViewBounds()}.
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
        // Using a 64-pixel margin so objects with sprites or colliders don't disappear prematurely.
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
    // PARALLEL PATH (opt-in for large/scenes heavy draw)
    // ==========================================

    /**
     * Parallel rendering path for scenes with many objects doing expensive
     * per-frame drawing. Splits the viewport into horizontal strips and
     * renders each strip to its own BufferedImage via ForkJoin workers.
     * <p>
     * <b>Memory note:</b> Each strip allocates a BufferedImage. For the parallel
     * path to be beneficial, the per-object drawing cost must outweigh the
     * allocation + compositing overhead.
     * </p>
     */
    private static void renderParallel(Graphics2D g2, List<GameObject> visible, int viewW, int viewH) {
        int numStrips = Math.min(MAX_STRIPS, viewH / MIN_STRIP_HEIGHT);
        int stripH = viewH / numStrips;

        // Assign objects to strips based on their world Y position
        @SuppressWarnings("unchecked")
        List<GameObject>[] stripObjects = new List[numStrips];
        for (int i = 0; i < numStrips; i++) {
            stripObjects[i] = new ArrayList<>();
        }

        int stripY0 = 0;
        for (int stripIdx = 0; stripIdx < numStrips; stripIdx++) {
            int stripY1 = (stripIdx == numStrips - 1) ? viewH : stripY0 + stripH;
            int sY0 = stripY0;
            int sY1 = stripY1;
            stripY0 = stripY1;

            for (GameObject obj : visible) {
                int objWorldY = obj.getGameObject_YPos();
                if (objWorldY >= sY0 && objWorldY < sY1) {
                    stripObjects[stripIdx].add(obj);
                }
            }
        }

        // Create and execute strip render tasks
        @SuppressWarnings("unchecked")
        StripTask[] tasks = new StripTask[numStrips];
        stripY0 = 0;
        for (int i = 0; i < numStrips; i++) {
            int sY0 = stripY0;
            int sY1 = (i == numStrips - 1) ? viewH : stripY0 + stripH;
            stripY0 = sY1;

            if (stripObjects[i].size() < MIN_OBJECTS_FOR_PARALLEL) {
                // Too few objects for this strip to be worth parallelising;
                // render it directly on the main Graphics2D.
                renderSequential(g2, stripObjects[i]);
                tasks[i] = null;
            } else {
                tasks[i] = new StripTask(stripObjects[i], viewW, sY0, sY1);
            }
        }

        // ForkJoin the remaining strip tasks
        List<StripTask> toFork = new ArrayList<>();
        for (StripTask t : tasks) {
            if (t != null) toFork.add(t);
        }
        if (!toFork.isEmpty()) {
            pool.invoke(new RenderAllTask(toFork.toArray(new StripTask[0])));
        }

        // Composite strip results onto main Graphics2D
        for (StripTask task : tasks) {
            if (task != null && task.stripImage != null) {
                g2.drawImage(task.stripImage, 0, task.stripTop, null);
                task.stripImage.flush();
            }
        }
    }

    // ==========================================
    // STRIP RENDER TASK
    // ==========================================

    private static final class StripTask extends RecursiveAction {

        private final List<GameObject> objects;
        private final int viewW;
        private final int stripTop;
        private final int stripBottom;

        volatile BufferedImage stripImage;

        StripTask(List<GameObject> objects, int viewW, int stripTop, int stripBottom) {
            this.objects = objects;
            this.viewW = viewW;
            this.stripTop = stripTop;
            this.stripBottom = stripBottom;
        }

        @Override
        protected void compute() {
            if (objects.isEmpty()) return;

            int stripH = stripBottom - stripTop;
            BufferedImage img = new BufferedImage(viewW, stripH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            g2.translate(0, -stripTop);

            for (GameObject obj : objects) {
                List<ScriptObject> scripts = obj.getGameObjectScripts();
                if (scripts != null) {
                    for (ScriptObject script : scripts) {
                        script.Render(g2, obj);
                    }
                }
            }

            g2.dispose();
            this.stripImage = img;
        }
    }

    // ==========================================
    // TOP-LEVEL RECURSIVE ACTION
    // ==========================================

    private static final class RenderAllTask extends RecursiveAction {

        private final StripTask[] tasks;
        private final int start, end;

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