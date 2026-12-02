package engine;

/**
 * Callback interface for receiving notifications when the scene hierarchy changes.
 * <p>
 * Implementations are registered via {@link Scene#addListener(SceneListener)} and
 * are notified whenever GameObjects are added, removed, or rearranged in the scene.
 * The primary consumer is {@link main.ObjectPanel} which refreshes its tree view.
 * </p>
 */
public interface SceneListener {
	/**
	 * Called when the scene's GameObject hierarchy has changed
	 * (e.g. object added, removed, renamed, or parent changed).
	 */
	void onHierarchyChanged();

	/**
	 * Called when something in the scene changed that a view may need to show,
	 * such as an edited property or a new selection. Views repaint here instead
	 * of on a timer.
	 */
	default void onSceneChanged() {}
}
