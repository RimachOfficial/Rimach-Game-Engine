package engine;

/**
 * Shared scene update logic used by both {@code GamePanel} and
 * {@code GamePreviewWindow}.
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
     * Phases called in order: EarlyUpdate → Update → FixedUpdate → LateUpdate.
     * This guarantees colliders are registered (EarlyUpdate) BEFORE any
     * overlap queries run (Update/FixedUpdate).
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
            for (GameObject obj : activeScene.getAllGameObjectsFlat()) {
                components.TilemapComponent tm = obj.GetComponent(components.TilemapComponent.class);
                if (tm != null) {
                    found = tm;
                    break;
                }
            }
            cs.setTilemap(found);
        }

        // 2. Per-phase sweeps across ALL objects (global phase ordering)
        //    FixedUpdate (physics/collision) runs before Update (gameplay reactions)
        //    to match Unity convention: register colliders → move → react → camera follow
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runPhaseEarlyUpdate();
        }
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runPhaseFixedUpdate();
        }
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runPhaseUpdate();
        }
        for (GameObject obj : activeScene.GetGameObjects()) {
            obj.runPhaseLateUpdate();
        }
    }
}