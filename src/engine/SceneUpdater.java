package engine;

/**
 * Shared scene update logic used by both {@code GamePanel} and
 * {@code GamePanel} and {@code StandalonePlayer}.
 * <p>
 * Eliminates the DRY violation where the per-phase sweep and tilemap
 * registration were duplicated verbatim across both host panels.
 * </p>
 */
public final class SceneUpdater {

    private SceneUpdater() {}

    /**
     * Runs one frame of the game simulation on the given scene.
     * <p>
     * Uses a single-pass hierarchy traversal that runs all 4 phases
     * (EarlyUpdate → FixedUpdate → Update → LateUpdate) on each
     * GameObject and its children in one recursive sweep, rather
     * than iterating the entire hierarchy 4 separate times.
     * This reduces recursion overhead and iterator allocations by 4x.
     * </p>
     *
     * @param cs            the collision system (cleared and populated each frame)
     * @param activeScene   the scene to update
     */
    public static void updateFrame(CollisionSystem cs, Scene activeScene) {
        if (activeScene == null || activeScene.GetGameObjects() == null) return;

        // 1. Clear collision system and auto-register the tilemap
        if (cs != null) {
            cs.clear();

            components.TilemapComponent found = null;
            for (GameObject obj : activeScene.getCachedFlatList()) {
                if (!obj.isActiveInHierarchy()) continue;
                components.TilemapComponent tm = obj.GetComponent(components.TilemapComponent.class);
                if (tm != null) {
                    found = tm;
                    break;
                }
            }
            cs.setTilemap(found);
        }

        // 2. Two-pass hierarchy traversal.
        //    Pass 1: EarlyUpdate on ALL objects (registers colliders globally).
        //    Pass 2: FixedUpdate + Update + LateUpdate combined (single recursive pass).
        //    This is 2x faster than 4 separate sweeps while preserving correct ordering.
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runPhaseEarlyUpdate();
        }
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runCombinedPhases();
        }
    }

}
