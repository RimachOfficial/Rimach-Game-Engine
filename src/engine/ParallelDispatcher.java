package engine;

import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;

/**
 * Dispatches ScriptObject lifecycle phases across multiple threads using
 * Java's ForkJoinPool (work-stealing thread pool).
 * <p>
 * Each update phase (EarlyUpdate, Update, LateUpdate, FixedUpdate) is executed
 * as a separate parallel fork-join task with a barrier between phases — all
 * EarlyUpdates complete before any Update starts, preserving the contract.
 * Unlike the per-object sequential loop in {@link GameObject#UpdateEachScriptTheGameObjectHas()},
 * this class flattens the hierarchy upfront and parallelizes across the flat list.
 * </p>
 *
 * <h3>Thread-Safety Contract</h3>
 * <p>
 * Scripts executed in parallel threads <b>must not</b> modify shared static state
 * or other GameObjects' fields directly. Doing so can cause data races and
 * {@link java.util.ConcurrentModificationException}. The following rules apply:
 * </p>
 * <ul>
 *   <li><b>Read-only access</b> to other GameObjects' fields is safe.</li>
 *   <li><b>Writing</b> to the current script's own fields (on the assigned GameObject)
 *       is safe because each GameObject is processed by only one thread.</li>
 *   <li><b>Writing</b> to other GameObjects or shared static collections is
 *       <b>not thread-safe</b>. Use {@code SendMessage} or schedule work for the
 *       main thread if cross-object mutation is needed.</li>
 *   <li>The script list on each {@link GameObject} is snapshotted once at the
 *       start of each dispatch, so concurrent modifications by the editor UI
 *       will not cause a {@link java.util.ConcurrentModificationException}.</li>
 * </ul>
 *
 * <h3>Debug Mode</h3>
 * <p>
 * When enabled via {@link #setDebugMode(boolean)}, scripts executed in parallel
 * are wrapped in a try-catch that catches and logs any runtime exceptions
 * (including {@link java.util.ConcurrentModificationException}) to stderr,
 * preventing one misbehaving script from crashing the entire frame.
 * </p>
 *
 * <h3>Sequential Fallback</h3>
 * <p>
 * If the scene has fewer than {@link #SEQUENTIAL_THRESHOLD} objects, or if
 * {@link #setParallelDispatchEnabled(boolean)} is set to {@code false}, the
 * dispatcher runs all phases sequentially on the calling thread. This avoids
 * ForkJoin overhead for small scenes.
 * </p>
 *
 * <p>Usage (unchanged):
 * <pre>{@code
 * import engine.ParallelDispatcher;
 * ...
 * ParallelDispatcher.dispatch(scene.getAllGameObjectsFlat(), deltaSec);
 * }</pre>
 * </p>
 */
public final class ParallelDispatcher {

    /** Minimum objects per task before splitting. */
    private static final int THRESHOLD = 8;

    /**
     * If the scene has fewer than this many active objects, run sequentially
     * to avoid ForkJoin overhead. Default: 20.
     */
    private static final int SEQUENTIAL_THRESHOLD = 20;

    /** The common ForkJoinPool. */
    private static final ForkJoinPool pool = ForkJoinPool.commonPool();

    /** Whether parallel dispatch is enabled. Default: true. */
    private static volatile boolean parallelDispatchEnabled = true;

    /** Whether debug mode (try-catch wrapping) is enabled. Default: false. */
    private static volatile boolean debugMode = false;

    private ParallelDispatcher() {}

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Dispatches all lifecycle phases on the given flat list of GameObjects.
     * <p>
     * Phases run sequentially (EarlyUpdate → Update → LateUpdate → FixedUpdate)
     * but each phase is parallelized across the objects using ForkJoin.
     * Scripts are sorted by {@link ScriptObject#getExecutionOrder()} <b>once</b>
     * per object per dispatch (not once per phase).
     * </p>
     *
     * @param objects  flat list of ALL GameObjects in the scene (root + children)
     * @param deltaSec seconds elapsed since the last tick
     */
    public static void dispatch(List<GameObject> objects, float deltaSec) {
        if (objects == null || objects.isEmpty()) return;

        // Build a snapshot of (GameObject, sorted scripts[]) for the entire frame.
        Entry[] entries = new Entry[objects.size()];
        int count = 0;
        for (GameObject obj : objects) {
            if (!obj.isActive()) continue;
            List<ScriptObject> raw = obj.getGameObjectScripts();
            if (raw == null || raw.isEmpty()) continue;

            // Snapshot and sort once
            List<ScriptObject> sorted = new java.util.ArrayList<>(raw);
            sorted.sort(java.util.Comparator.comparingInt(ScriptObject::getExecutionOrder));
            entries[count++] = new Entry(obj, sorted);
        }

        if (count == 0) return;
        if (count < entries.length) {
            Entry[] trimmed = new Entry[count];
            System.arraycopy(entries, 0, trimmed, 0, count);
            entries = trimmed;
        }

        // Decide: sequential or parallel?
        if (!parallelDispatchEnabled || count <= SEQUENTIAL_THRESHOLD) {
            if (!parallelDispatchEnabled) {
                // Log once if first sequential run due to config
                if (debugMode) {
                    System.err.println("[ParallelDispatcher] Parallel dispatch disabled by config"
                        + " -- running " + count + " objects sequentially.");
                }
            }
            runSequential(entries, deltaSec);
        } else {
            if (debugMode) {
                System.err.println("[ParallelDispatcher] Parallel dispatch: "
                    + count + " objects across phases.");
            }
            runParallel(entries, deltaSec);
        }
    }

    // ==========================================
    // SEQUENTIAL PATH (for small scenes or when disabled)
    // ==========================================

    private static void runSequential(Entry[] entries, float deltaSec) {
        for (Entry entry : entries) {
            GameObject obj = entry.object();
            if (!obj.isActive()) continue;

            for (ScriptObject script : entry.sortedScripts()) {
                if (engine.net.NetworkIdentity.shouldSkipOnClient(obj, script)) continue;
                if (debugMode) {
                    try {
                        script.EarlyUpdate(obj);
                    } catch (Exception e) {
                        System.err.println("[ParallelDispatcher] Exception in "
                            + script.getClass().getSimpleName() + ".EarlyUpdate: " + e.getMessage());
                    }
                } else {
                    script.EarlyUpdate(obj);
                }
            }
        }
        for (Entry entry : entries) {
            GameObject obj = entry.object();
            if (!obj.isActive()) continue;

            for (ScriptObject script : entry.sortedScripts()) {
                if (engine.net.NetworkIdentity.shouldSkipOnClient(obj, script)) continue;
                if (debugMode) {
                    try {
                        script.Update(obj);
                    } catch (Exception e) {
                        System.err.println("[ParallelDispatcher] Exception in "
                            + script.getClass().getSimpleName() + ".Update: " + e.getMessage());
                    }
                } else {
                    script.Update(obj);
                }
            }
        }
        for (Entry entry : entries) {
            GameObject obj = entry.object();
            if (!obj.isActive()) continue;

            for (ScriptObject script : entry.sortedScripts()) {
                if (engine.net.NetworkIdentity.shouldSkipOnClient(obj, script)) continue;
                if (debugMode) {
                    try {
                        script.LateUpdate(obj);
                    } catch (Exception e) {
                        System.err.println("[ParallelDispatcher] Exception in "
                            + script.getClass().getSimpleName() + ".LateUpdate: " + e.getMessage());
                    }
                } else {
                    script.LateUpdate(obj);
                }
            }
        }
        for (Entry entry : entries) {
            GameObject obj = entry.object();
            if (!obj.isActive()) continue;

            for (ScriptObject script : entry.sortedScripts()) {
                if (engine.net.NetworkIdentity.shouldSkipOnClient(obj, script)) continue;
                if (debugMode) {
                    try {
                        script.FixedUpdate(obj);
                    } catch (Exception e) {
                        System.err.println("[ParallelDispatcher] Exception in "
                            + script.getClass().getSimpleName() + ".FixedUpdate: " + e.getMessage());
                    }
                } else {
                    script.FixedUpdate(obj);
                }
            }
        }
    }

    // ==========================================
    // PARALLEL PATH
    // ==========================================

    private static void runParallel(Entry[] entries, float deltaSec) {
        // Phase 1: EarlyUpdate
        pool.invoke(new PhaseAction(entries, 0, entries.length, Phase.EARLY_UPDATE));

        // Phase 2: Update
        pool.invoke(new PhaseAction(entries, 0, entries.length, Phase.UPDATE));

        // Phase 3: LateUpdate
        pool.invoke(new PhaseAction(entries, 0, entries.length, Phase.LATE_UPDATE));

        // Phase 4: FixedUpdate
        pool.invoke(new PhaseAction(entries, 0, entries.length, Phase.FIXED_UPDATE));
    }

    // ==========================================
    // PUBLIC CONFIGURATION
    // ==========================================

    /**
     * Returns whether parallel dispatch is enabled.
     * <p>
     * When enabled (default), scenes with more than {@value #SEQUENTIAL_THRESHOLD}
     * objects use ForkJoin parallelism. When disabled, all scripts run sequentially
     * on the calling thread.
     * </p>
     *
     * @return true if parallel dispatch may be used
     */
    public static boolean isParallelDispatchEnabled() {
        return parallelDispatchEnabled;
    }

    /**
     * Enables or disables parallel dispatch.
     * <p>
     * When disabled, all scripts run sequentially on the calling thread.
     * This is useful for debugging or for scenes where thread overhead
     * outweighs the benefit.
     * </p>
     *
     * @param enabled true to allow ForkJoin parallelism (default: true)
     */
    public static void setParallelDispatchEnabled(boolean enabled) {
        parallelDispatchEnabled = enabled;
        System.out.println("[ParallelDispatcher] Parallel dispatch "
            + (enabled ? "enabled" : "disabled") + ".");
    }

    /**
     * Returns whether debug mode is enabled.
     * <p>
     * In debug mode, every script invocation is wrapped in a try-catch that
     * logs exceptions (including {@link java.util.ConcurrentModificationException})
     * to stderr, preventing one misbehaving script from crashing the frame.
     * </p>
     *
     * @return true if debug mode is active
     */
    public static boolean isDebugMode() {
        return debugMode;
    }

    /**
     * Enables or disables debug mode.
     * <p>
     * When enabled, script invocations are wrapped in try-catch blocks that
     * catch and log any {@link Throwable} (including
     * {@link java.util.ConcurrentModificationException}) to stderr.
     * This adds a small per-invocation overhead and should be disabled in
     * production builds.
     * </p>
     *
     * @param debug true to enable exception-catching wrappers
     */
    public static void setDebugMode(boolean debug) {
        debugMode = debug;
        System.out.println("[ParallelDispatcher] Debug mode "
            + (debug ? "enabled" : "disabled") + ".");
    }

    /**
     * Returns the sequential threshold (minimum object count below which
     * scripts run on the calling thread instead of ForkJoin).
     *
     * @return the threshold (default: {@value #SEQUENTIAL_THRESHOLD})
     */
    public static int getSequentialThreshold() {
        return SEQUENTIAL_THRESHOLD;
    }

    // ==========================================
    // INTERNAL DATA
    // ==========================================

    /**
     * Binds a GameObject to its pre-sorted script list for this dispatch cycle.
     */
    private record Entry(GameObject object, List<ScriptObject> sortedScripts) {}

    // ==========================================
    // PHASE ENUM
    // ==========================================

    private enum Phase {
        EARLY_UPDATE,
        UPDATE,
        LATE_UPDATE,
        FIXED_UPDATE
    }

    // ==========================================
    // RECURSIVE ACTION (parallel fork-join task)
    // ==========================================

    /**
     * A fork-join task that executes a single phase on a range of entries.
     * If the range is above {@link #THRESHOLD}, it splits into two subtasks
     * that run in parallel.
     * <p>
     * In debug mode, each script invocation is wrapped in a try-catch that
     * logs exceptions to stderr.
     * </p>
     */
    private static final class PhaseAction extends RecursiveAction {
        private static final long serialVersionUID = 1L;

        private final transient Entry[] entries;
        private final int start;
        private final int end;
        private final Phase phase;

        PhaseAction(Entry[] entries, int start, int end, Phase phase) {
            this.entries = entries;
            this.start = start;
            this.end = end;
            this.phase = phase;
        }

        @Override
        protected void compute() {
            int length = end - start;

            if (length <= THRESHOLD) {
                for (int i = start; i < end; i++) {
                    Entry entry = entries[i];
                    GameObject obj = entry.object();
                    if (!obj.isActive()) continue;

                    for (ScriptObject script : entry.sortedScripts()) {
                        if (debugMode) {
                            try {
                                invokePhase(script, obj);
                            } catch (Exception e) {
                                System.err.println("[ParallelDispatcher] Exception in "
                                    + script.getClass().getSimpleName() + "." + phase
                                    + " on \"" + obj.Get_GameObjectName() + "\": "
                                    + e.getClass().getSimpleName() + ": " + e.getMessage());
                            }
                        } else {
                            invokePhase(script, obj);
                        }
                    }
                }
            } else {
                int mid = start + length / 2;
                PhaseAction left  = new PhaseAction(entries, start, mid, phase);
                PhaseAction right = new PhaseAction(entries, mid, end, phase);
                invokeAll(left, right);
            }
        }

        private void invokePhase(ScriptObject script, GameObject obj) {
            if (engine.net.NetworkIdentity.shouldSkipOnClient(obj, script)) return;
            switch (phase) {
                case EARLY_UPDATE: script.EarlyUpdate(obj); break;
                case UPDATE:       script.Update(obj);       break;
                case LATE_UPDATE:  script.LateUpdate(obj);   break;
                case FIXED_UPDATE: script.FixedUpdate(obj);  break;
            }
        }
    }
}