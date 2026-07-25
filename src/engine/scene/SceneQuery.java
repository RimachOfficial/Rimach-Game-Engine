package engine.scene;

import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import main.ConsolePanel;

/**
 * Centralized scene query utilities.
 * <p>
 * Extracted from static helper methods on {@link GameObject} to provide a
 * single source of truth for scene-wide queries like finding GameObjects
 * by name or finding components by type.
 * </p>
 *
 * <p>All methods operate on an explicit {@link Scene} parameter rather than
 * relying on {@code main.Main.activeScene}, making them testable and
 * decoupled from the editor singleton.
 * </p>
 */
public final class SceneQuery {

    private SceneQuery() {}

    /**
     * Finds a GameObject by name in the given scene.
     *
     * @param scene the scene to search
     * @param name  the exact name of the GameObject to find
     * @return the GameObject if found, or null if not found
     */
    public static GameObject find(Scene scene, String name) {
        if (scene == null) {
            ConsolePanel.writeLine("SceneQuery.find: No active scene.");
            return null;
        }
        GameObject obj = scene.findGameObject(name);
        if (obj == null) {
            ConsolePanel.writeLine("SceneQuery.find: Object '" + name + "' not found in scene.");
        }
        return obj;
    }

    /**
     * Finds a GameObject by name and returns a component of the specified type
     * attached to it.
     *
     * @param <T>           the type of component to retrieve
     * @param scene         the scene to search
     * @param objectName    the name of the GameObject
     * @param componentType the class object for the component type
     * @return the component if found, or null if the object or component is missing
     */
    public static <T extends ScriptObject> T findComponent(Scene scene, String objectName, Class<T> componentType) {
        GameObject obj = find(scene, objectName);
        if (obj == null) return null;
        T component = obj.GetComponent(componentType);
        if (component == null) {
            ConsolePanel.writeLine("SceneQuery.findComponent: Component '"
                + componentType.getSimpleName() + "' not found on '" + objectName + "'.");
        }
        return component;
    }

    /**
     * Reflection-based variant of {@link #findComponent(Scene, String, Class)}.
     * Useful when the component class is not known at compile time.
     *
     * @param scene       the scene to search
     * @param objectName  the name of the GameObject
     * @param className   the fully qualified class name of the component
     * @return the component cast to ScriptObject, or null if not found
     */
    public static ScriptObject findComponent(Scene scene, String objectName, String className) {
        try {
            Class<?> clazz = Class.forName(className);
            if (!ScriptObject.class.isAssignableFrom(clazz)) {
                ConsolePanel.writeLine("SceneQuery.findComponent: Class '"
                    + className + "' does not implement ScriptObject.");
                return null;
            }
            @SuppressWarnings("unchecked")
            Class<? extends ScriptObject> scriptClass = (Class<? extends ScriptObject>) clazz;
            return findComponent(scene, objectName, scriptClass);
        } catch (ClassNotFoundException e) {
            ConsolePanel.writeLine("SceneQuery.findComponent: Class '"
                + className + "' not found.");
            return null;
        }
    }
}
