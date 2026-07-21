package engine;

import java.awt.Graphics2D;

/**
 * Interface for all scriptable components attached to GameObjects.
 * <p>
 * Execution order follows Unity's pattern:
 * <ol>
 *   <li>{@link #EarlyUpdate(GameObject)} - Input, camera setup (default order 0)</li>
 *   <li>{@link #Update(GameObject)} - Gameplay logic (default order 0)</li>
 *   <li>{@link #LateUpdate(GameObject)} - Camera follow, UI (default order 0)</li>
 *   <li>{@link #FixedUpdate(GameObject)} - Physics (default order 0)</li>
 *   <li>{@link #Render(java.awt.Graphics2D, GameObject)} - Drawing (sorted by {@link #getRenderOrder()})</li>
 * </ol>
 * <p>
 * Scripts with the same priority maintain insertion order (stable sort).
 * Override {@link #getExecutionOrder()} and {@link #getRenderOrder()} to control ordering.
 */
public interface ScriptObject {

    // ==========================================
    // EXECUTION PHASES (in order)
    // ==========================================

    /**
     * Called first each frame. Use for input polling, camera setup, etc.
     * @param parent the GameObject this script is attached to
     */
    default void EarlyUpdate(GameObject parent) {}

    /**
     * Called after EarlyUpdate. Main gameplay logic goes here.
     * @param parent the GameObject this script is attached to
     */
    void Update(GameObject parent);

    /**
     * Called after Update. Use for camera follow, UI positioning, etc.
     * @param parent the GameObject this script is attached to
     */
    default void LateUpdate(GameObject parent) {}

    /**
     * Called at fixed timestep (if physics system is implemented).
     * Currently called once per frame after LateUpdate.
     * @param parent the GameObject this script is attached to
     */
    default void FixedUpdate(GameObject parent) {}

    // ==========================================
    // RENDERING
    // ==========================================

    /**
     * Called for custom rendering. Scripts are sorted by {@link #getRenderOrder()}.
     * @param g2 graphics context
     * @param parent the GameObject this script is attached to
     */
    default void Render(Graphics2D g2, GameObject parent) {}

    // ==========================================
    // PRIORITY / ORDERING
    // ==========================================

    /**
     * Execution priority for EarlyUpdate/Update/LateUpdate/FixedUpdate.
     * Lower values execute first. Default is 0.
     * @return execution order (negative = earlier, positive = later)
     */
    default int getExecutionOrder() { return 0; }

    /**
     * Render priority. Lower values render first (behind).
     * Default is 0.
     * @return render order (negative = behind, positive = in front)
     */
    default int getRenderOrder() { return 0; }
}