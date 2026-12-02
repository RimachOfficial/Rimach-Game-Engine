package engine;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Static rendering pipeline shared by {@code GamePanel} and
 * and {@code StandalonePlayer}.
 * <p>
 * Eliminates the duplicated {@code paintComponent} rendering logic that was previously
 * identical (or nearly identical) across all three host panels.
 * </p>
 */
public final class SceneRenderer {

    /** Largest target (in pixels per side) that threaded rendering will allocate images for. */
    private static final int MAX_TARGET_SIZE = 8192;

    private SceneRenderer() {}

    /**
     * Renders the full game scene: optionally applies camera transform + screen shake,
     * draws all script renderers sorted by render layer and per-script render order,
     * renders particles (if in gameplay), then restores the transform.
     * <p>
     * Particles are rendered via direct pixel buffer (not Java2D shapes) for
     * maximum performance. The camera transform is undone before particle
     * rendering so particles are drawn in screen space.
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
        java.util.concurrent.locks.ReentrantLock lock = EngineContext.getSceneLock();
        lock.lock();
        try {
            if (applyGameplayEffects) {
                // Camera transform FIRST, then screen shake in camera space
                camera.applyTransform(g2);
                g2.translate(ScreenShake.getOffsetX(), ScreenShake.getOffsetY());
            }

            // Gather + sort by render layer (stable, so equal layers keep scene order)
            flatList.clear();
            flatList.addAll(scene.getCachedFlatList());
            flatList.sort(Comparator.comparingInt(GameObject::getRenderLayer));

            // Draw each object's scripts in render order, on several threads for big scenes
            // Threads draw into images the size of the target; for targets without a
            // sensible pixel size, ParallelRenderer stays on this thread.
            java.awt.Rectangle device = g2.getDeviceConfiguration().getBounds();
            int viewW = device.width <= MAX_TARGET_SIZE ? device.width : 0;
            int viewH = device.height <= MAX_TARGET_SIZE ? device.height : 0;
            ParallelRenderer.render(g2, flatList, viewW, viewH);

            if (applyGameplayEffects) {
                // Undo screen shake first, then restore camera transform
                // so particle buffer rendering happens in screen space
                g2.translate(-ScreenShake.getOffsetX(), -ScreenShake.getOffsetY());
                camera.restoreTransform(g2);

                // Render particles into pixel buffer (screen space) — single drawImage call
                ParticleEmitter.render(g2);

                // Toolkit.sync() removed — Swing double-buffering handles buffer swaps
                // and sync() can block 1-8ms on Linux via X11 display flush.
                // If VSYNC is needed later, implement at the JFrame level instead.
            }
        } finally {
            lock.unlock();
        }
    }
}