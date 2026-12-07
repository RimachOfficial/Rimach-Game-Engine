package engine;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Calls the optional script interfaces ({@link ScreenSpaceRenderer},
 * {@link PlayStartListener}, {@link PlayStopListener}) on every script in a scene, so launchers and the
 * editor never need to know about a particular game's scripts.
 */
public final class ScriptHooks {

    private ScriptHooks() {}

    /**
     * Draws every screen-space HUD on an active object, in scene order.
     */
    public static void renderScreenSpace(Scene scene, Graphics2D g2,
                                         int viewX, int viewY, int viewW, int viewH) {
        if (scene == null || g2 == null || viewW <= 0 || viewH <= 0) return;
        for (GameObject obj : snapshot(scene)) {
            if (!obj.isActiveInHierarchy()) continue;
            for (ScriptObject script : new ArrayList<>(obj.getGameObjectScripts())) {
                if (script instanceof ScreenSpaceRenderer) {
                    ((ScreenSpaceRenderer) script).renderScreenSpace(scene, g2, viewX, viewY, viewW, viewH);
                }
            }
        }
    }

    /**
     * Tells every script that its scene starts playing, including scripts on
     * inactive objects, before the scene's first frame.
     *
     * @param scene the scene that starts playing (ignored if null)
     */
    public static void notifyPlayStarted(Scene scene) {
        if (scene == null) return;
        for (GameObject obj : snapshot(scene)) {
            for (ScriptObject script : new ArrayList<>(obj.getGameObjectScripts())) {
                if (script instanceof PlayStartListener) {
                    try {
                        ((PlayStartListener) script).onPlayStarted(scene);
                    } catch (RuntimeException e) {
                        EngineLog.info("ScriptHooks: " + script.getClass().getSimpleName()
                            + ".onPlayStarted failed: " + e);
                    }
                }
            }
        }
    }

    /**
     * Tells every script that play has stopped, including scripts on inactive objects.
     */
    public static void notifyPlayStopped(Scene scene) {
        if (scene == null) return;
        for (GameObject obj : snapshot(scene)) {
            for (ScriptObject script : new ArrayList<>(obj.getGameObjectScripts())) {
                if (script instanceof PlayStopListener) {
                    try {
                        ((PlayStopListener) script).onPlayStopped();
                    } catch (RuntimeException e) {
                        EngineLog.info("ScriptHooks: " + script.getClass().getSimpleName()
                            + ".onPlayStopped failed: " + e);
                    }
                }
            }
        }
    }

    /**
     * Tells every script in a scene that was just loaded during play, kept
     * objects included, which scene it is now in.
     *
     * @param scene the loaded scene (ignored if null)
     */
    public static void notifySceneLoaded(Scene scene) {
        if (scene == null) return;
        for (GameObject obj : snapshot(scene)) {
            for (ScriptObject script : new ArrayList<>(obj.getGameObjectScripts())) {
                if (script instanceof SceneLoadListener) {
                    try {
                        ((SceneLoadListener) script).onSceneLoaded(scene);
                    } catch (RuntimeException e) {
                        EngineLog.info("ScriptHooks: " + script.getClass().getSimpleName()
                            + ".onSceneLoaded failed: " + e);
                    }
                }
            }
        }
    }

    /**
     * The scene's global time, from its first {@link ITimeProvider} script, or
     * {@code null} if it has none.
     */
    public static Float getGlobalTime(Scene scene) {
        if (scene == null) return null;
        for (GameObject obj : scene.getAllGameObjectsFlat()) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script instanceof ITimeProvider) return ((ITimeProvider) script).getTime();
            }
        }
        return null;
    }

    /** Sets the time of every {@link ITimeProvider} script in the scene. */
    public static void setGlobalTime(Scene scene, float time) {
        if (scene == null) return;
        for (GameObject obj : scene.getAllGameObjectsFlat()) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script instanceof ITimeProvider) ((ITimeProvider) script).setTime(time);
            }
        }
    }

    private static List<GameObject> snapshot(Scene scene) {
        List<GameObject> all = scene.getAllGameObjectsFlat();
        return all != null ? new ArrayList<>(all) : new ArrayList<>();
    }
}
