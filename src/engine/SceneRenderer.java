package engine;

import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Static rendering pipeline shared by {@code GamePanel}, {@code GamePreviewWindow},
 * and {@code StandalonePlayer}.
 * <p>
 * Eliminates the duplicated {@code paintComponent} rendering logic that was previously
 * identical (or nearly identical) across all three host panels.
 * </p>
 */
public final class SceneRenderer {

    private SceneRenderer() {}

    /**
     * Renders the full game scene: optionally applies camera transform + screen shake,
     * draws all script renderers sorted by render layer and per-script render order,
     * renders particles (if in gameplay), then restores the transform.
     *
     * @param g2                    the graphics context
     * @param camera                the active camera
     * @param scene                 the scene containing GameObjects to render
     * @param flatList              a reusable working list (cleared and populated each frame)
     * @param applyGameplayEffects  {@code true} to apply camera transform, screen shake,
     *                              particle rendering, and {@code Toolkit.sync()};
     *                              {@code false} for the editor view (no camera/particles)
     */
    public static void renderScene(Graphics2D g2, Camera camera, Scene scene,
                                   List<GameObject> flatList, boolean applyGameplayEffects) {
        if (applyGameplayEffects) {
            // Camera transform FIRST, then screen shake in camera space
            camera.applyTransform(g2);
            g2.translate(ScreenShake.getOffsetX(), ScreenShake.getOffsetY());
        }

        // Gather + sort by render layer
        flatList.clear();
        flatList.addAll(scene.getCachedFlatList());
        flatList.sort(Comparator.comparingInt(GameObject::getRenderLayer));

        // Render each object's scripts sorted by render order
        for (GameObject obj : flatList) {
            ArrayList<ScriptObject> scripts = obj.getGameObjectScripts();
            if (scripts != null && !scripts.isEmpty()) {
                // Stable sort — equal priorities maintain insertion order
                ArrayList<ScriptObject> sorted = new ArrayList<>(scripts);
                sorted.sort(Comparator.comparingInt(ScriptObject::getRenderOrder));
                for (ScriptObject script : sorted) {
                    script.Render(g2, obj);
                }
            }
        }

        if (applyGameplayEffects) {
            // Particles in world space (camera transform still active)
            ParticleEmitter.render(g2);

            // Undo screen shake first, then restore camera transform
            g2.translate(-ScreenShake.getOffsetX(), -ScreenShake.getOffsetY());
            camera.restoreTransform(g2);

            Toolkit.getDefaultToolkit().sync();
        }
    }
}