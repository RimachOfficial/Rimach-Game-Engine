package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import main.Main;

/**
 * Command to delete a GameObject from the scene.
 * Stores a JSON snapshot of the object so it can be restored on undo.
 */
public class DeleteObjectCommand implements Command {

    private final String objectJson;
    private final GameObject parent;
    @SuppressWarnings("unused")
    private final int index;
    private final String objectName;

    /**
     * @param obj the GameObject to delete
     */
    public DeleteObjectCommand(GameObject obj) {
        // Store parent info before deletion
        this.parent = obj.getParent();
        this.objectName = obj.Get_GameObjectName();

        // Compute the index among siblings (or root list) to preserve order
        if (parent != null) {
            this.index = parent.getChildren().indexOf(obj);
        } else if (Main.activeScene != null) {
            this.index = Main.activeScene.GetGameObjects().indexOf(obj);
        } else {
            this.index = -1;
        }

        // Serialize the object to JSON for restoration
        Gson gson = new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .create();
        this.objectJson = gson.toJson(obj);
    }

    @Override
    public void execute() {
        // Find the object by name in the current scene
        GameObject obj = findObject();
        if (obj != null && Main.activeScene != null) {
            Main.activeScene.remove_GameObject(obj);
        }
    }

    @Override
    public void undo() {
        if (Main.activeScene == null) return;

        // Deserialize the object from JSON
        Gson gson = new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .create();
        GameObject restored = gson.fromJson(objectJson, GameObject.class);

        // Restore parent-child relationships within the restored subtree
        restoreGameObjectParents(restored);

        // Re-add at the correct position
        if (parent != null) {
            // Add as child of the original parent
            parent.addChild(restored);
        } else {
            // Add at root level
            Main.activeScene.GetGameObjects().add(restored);
            Main.activeScene.notifyListeners();
        }
    }

    /**
     * Recursively restores parent pointers within a deserialized GameObject subtree.
     * This mirrors Scene.restoreParents() but works on a single GameObject root.
     */
    private void restoreGameObjectParents(GameObject parent) {
        if (parent.getChildren() != null) {
            for (GameObject child : parent.getChildren()) {
                child.setParent(parent);
                restoreGameObjectParents(child);
            }
        }
    }

    /**
     * Attempts to find the object in the current scene by name.
     */
    private GameObject findObject() {
        if (Main.activeScene != null) {
            return Main.activeScene.findGameObject(objectName);
        }
        return null;
    }

    @Override
    public String getDescription() {
        return "Delete '" + objectName + "'";
    }
}