package engine.scene;

import engine.GameObject;
import engine.Scene;

/**
 * Utility methods for GameObject hierarchy traversal and manipulation.
 * <p>
 * Consolidates duplicated logic that previously lived in
 * {@code DuplicateObjectCommand}, {@code PasteCommand}, and {@code Scene}.
 * </p>
 */
public final class HierarchyUtils {

    private HierarchyUtils() {}

    /**
     * Recursively attaches {@code FollowParentTransform} to all children
     * of the given object.
     *
     * @param obj the root object whose children should get the follow component
     */
    public static void attachFollowToAllChildren(GameObject obj) {
        for (GameObject child : obj.getChildren()) {
            Scene.attachFollowParentTransform(child);
            attachFollowToAllChildren(child);
        }
    }

    /**
     * Recursively applies a positional offset to a GameObject and all its children.
     *
     * @param obj the root object to offset
     * @param dx  horizontal offset in pixels
     * @param dy  vertical offset in pixels
     */
    public static void offsetAllObjects(GameObject obj, int dx, int dy) {
        obj.setGameObject_XPos(obj.getGameObject_XPos() + dx);
        obj.setGameObject_YPos(obj.getGameObject_YPos() + dy);
        for (GameObject child : obj.getChildren()) {
            offsetAllObjects(child, dx, dy);
        }
    }

    /**
     * Recursively checks if any object in the given list has the specified name.
     *
     * @param list       the list of GameObjects to search
     * @param nameToCheck the name to look for
     * @return true if any object (or descendant) has the given name
     */
    public static boolean checkNameRecursive(java.util.ArrayList<GameObject> list, String nameToCheck) {
        for (GameObject obj : list) {
            if (obj.Get_GameObjectName().equals(nameToCheck)) return true;
            if (checkNameRecursive(obj.getChildren(), nameToCheck)) return true;
        }
        return false;
    }
}