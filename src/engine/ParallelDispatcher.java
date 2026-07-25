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
 * <p>
 * Unlike the per-object sequential loop in {@link GameObject#UpdateEachScriptTheGameObjectHas()},
 * this class flattens the hierarchy upfront and parallelizes across the flat list.
 * <p>
 * <b>Thread-safety:</b> The script list on each {@link GameObject} is snapshotted
 * once at the start of each dispatch, so concurrent modifications by the editor
 * UI will not cause a {@link java.util.ConcurrentModificationException}. Scripts
 * added or removed mid-dispatch will not be visible until the next dispatch call.
 * </p>
 *
 * <p>Usage (replaces the per-object loop in GamePanel.updateEachObject):
 * <pre>{@code
 * import engine.ParallelDispatcher;
 * ...
 * ParallelDispatcher.dispatch(scene.getAllGameObjectsFlat(), deltaSec);
 * }</pre>
 * </p>
 */
public final class ParallelDispatcher {

    /** Minimum objects per task before splitting (tune for your CPU core count). */
    private static final int THRESHOLD = 8;

    /** The common ForkJoinPool — shared across the JVM, uses work-stealing. */
    private static final ForkJoinPool pool = ForkJoinPool.commonPool();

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
     * @param deltaSec seconds elapsed since the last tick (unused; ScriptObject
     *                 lifecycle methods do not currently accept delta time)
     */
    public static void dispatch(List<GameObject> objects, float deltaSec) {
        if (objects == null || objects.isEmpty()) return;

        // Build a snapshot of (GameObject, sorted scripts[]) for the entire frame.
        // This avoids sorting 4x per object and also protects against concurrent
        // modification if the editor adds/removes scripts during iteration.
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
            // Trim nulls from inactive objects
            Entry[] trimmed = new Entry[count];
            System.arraycopy(entries, 0, trimmed, 0, count);
            entries = trimmed;
        }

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
     */
    private static final class PhaseAction extends RecursiveAction {

        private final Entry[] entries;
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
                    // isActive() already filtered at snapshot time, but re-check
                    // in case a script in an earlier phase deactivated this object.
                    if (!obj.isActive()) continue;

                    for (ScriptObject script : entry.sortedScripts()) {
                        switch (phase) {
                            case EARLY_UPDATE: script.EarlyUpdate(obj); break;
                            case UPDATE:       script.Update(obj);       break;
                            case LATE_UPDATE:  script.LateUpdate(obj);   break;
                            case FIXED_UPDATE: script.FixedUpdate(obj);  break;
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
    }
}