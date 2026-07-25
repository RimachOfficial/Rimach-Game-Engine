package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import java.awt.Color;

/**
 * Command to duplicate a GameObject (including all children and scripts)
 * and place the copy at a configurable offset.
 * <p>
 * Uses Gson serialization/deserialization for deep copying, ensuring all
 * attached scripts and child objects are faithfully reproduced.
 * </p>
 */
public class DuplicateObjectCommand implements Command {

    private final Scene scene;
    private final GameObject original;
    private final int offsetX;
    private final int offsetY;
    private final GameObject parent;

    private GameObject copy;
    private String originalJson;

    /**
     * @param scene   the active scene
     * @param original the GameObject to duplicate
     * @param offsetX horizontal offset for the copy (e.g. 50)
     * @param offsetY vertical offset for the copy (e.g. 50)
     */
    public DuplicateObjectCommand(Scene scene, GameObject original, int offsetX, int offsetY) {
        this.scene = scene;
        this.original = original;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.parent = original.getParent();
    }

    @Override
    public void execute() {
        // Serialize the original (including entire child hierarchy and scripts)
        Gson gson = new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .registerTypeAdapter(Color.class, new ScriptObjectAdapter.ColorAdapter())
                .create();

        // Store JSON for potential redo (in case the copy reference is lost)
        originalJson = gson.toJson(original);

        // Build the deep copy from JSON
        copy = gson.fromJson(originalJson, GameObject.class);

        // Offset every object in the hierarchy so relative positions are preserved
        offsetAllObjects(copy, offsetX, offsetY);

        // Add to scene — Add_GameObjects automatically resolves name conflicts for the root
        // and attaches FollowParentTransform to the root if it has a parent.
        // For children deeper in the hierarchy, we attach FollowParentTransform manually.
        scene.Add_GameObjects(copy, parent);
        attachFollowToAllChildren(copy);

        // Resolve name conflicts for all children in the hierarchy
        resolveChildNames(copy);

        // Select the newly created copy
        scene.setSelectedObject(copy);
    }
    
    /**
     * Recursively attaches FollowParentTransform to all children of the given object.
     */
    private void attachFollowToAllChildren(GameObject obj) {
        for (GameObject child : obj.getChildren()) {
            Scene.attachFollowParentTransform(child);
            attachFollowToAllChildren(child);
        }
    }
    
    /**
     * Recursively resolves name conflicts for all children of the given object.
     * Since Add_GameObjects only renames the root, children may have names that
     * conflict with objects already in the scene or with other duplicated children.
     */
    private void resolveChildNames(GameObject parent) {
        for (GameObject child : parent.getChildren()) {
            String baseName = child.Get_GameObjectName();
            String resolvedName = baseName;
            int index = 1;
            
            // Append " (Copy)" to the base name first, then add [index] if still taken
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
            resolveChildNames(child);
        }
    }

    @Override
    public void undo() {
        if (copy != null && scene != null) {
            scene.remove_GameObject(copy);
        }
    }

    /**
     * Recursively applies a positional offset to a GameObject and all its children.
     * This ensures the duplicated hierarchy maintains the same relative spacing.
     */
    private void offsetAllObjects(GameObject obj, int dx, int dy) {
        obj.setGameObject_XPos(obj.getGameObject_XPos() + dx);
        obj.setGameObject_YPos(obj.getGameObject_YPos() + dy);
        for (GameObject child : obj.getChildren()) {
            offsetAllObjects(child, dx, dy);
        }
    }

    @Override
    public String getDescription() {
        return "Duplicate '" + original.Get_GameObjectName() + "'";
    }
}