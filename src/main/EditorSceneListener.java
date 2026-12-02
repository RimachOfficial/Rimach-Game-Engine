package main;

import engine.SceneListener;

/**
 * Keeps the editor's views in step with the scene. The hierarchy list is
 * rebuilt when objects are added, removed or moved, and the scene view
 * repaints when anything changes. Nothing redraws on a timer.
 */
public final class EditorSceneListener implements SceneListener {

    private final ObjectPanel hierarchy;
    private final EditorPanel sceneView;

    /**
     * @param hierarchy the hierarchy list, may be {@code null}
     * @param sceneView the scene view, may be {@code null}
     */
    public EditorSceneListener(ObjectPanel hierarchy, EditorPanel sceneView) {
        this.hierarchy = hierarchy;
        this.sceneView = sceneView;
    }

    @Override
    public void onHierarchyChanged() {
        if (hierarchy != null) hierarchy.RefreshList();
        if (sceneView != null) sceneView.markDirty();
    }

    @Override
    public void onSceneChanged() {
        if (sceneView != null) sceneView.repaint();
    }
}
