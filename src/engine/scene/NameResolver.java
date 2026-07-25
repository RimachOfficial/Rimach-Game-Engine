package engine.scene;

import engine.GameObject;
import engine.Scene;

/**
 * Utility for resolving name conflicts within a scene hierarchy.
 * <p>
 * Consolidates the duplicate {@code resolveChildNames()} logic that previously
 * lived in both {@code DuplicateObjectCommand} and {@code PasteCommand}.
 * </p>
 */
public final class NameResolver {

    private NameResolver() {}

    /**
     * Recursively resolves name conflicts for all children of the given object.
     * <p>
     * For each child, the base name is tried first. If taken, a " (Copy)" suffix
     * is appended. If still taken, an incrementing {@code [N]} suffix is used.
     * </p>
     *
     * @param parent the parent whose children should be renamed
     * @param scene  the scene to check name availability against
     */
    public static void resolveChildNames(GameObject parent, Scene scene) {
        for (GameObject child : parent.getChildren()) {
            String baseName = child.Get_GameObjectName();
            String resolvedName = baseName;
            int index = 1;

            while (scene.isNameTaken(resolvedName)) {
                if (index == 1) {
                    resolvedName = baseName + " (Copy)";
                } else {
                    resolvedName = baseName + " (Copy)[" + index + "]";
                }
                index++;
            }

            if (!resolvedName.equals(baseName)) {
                child.Set_GameObjectName(resolvedName);
            }

            // Recurse into this child's children
            resolveChildNames(child, scene);
        }
    }
}