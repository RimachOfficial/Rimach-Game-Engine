package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.ScriptObjectAdapter;
import main.Main;

/**
 * Command to cut (remove and store in clipboard) a GameObject.
 * Stores the object's JSON for clipboard and undo/redo.
 */
public class CutCommand implements Command {

    private final GameObject original;
    private final GameObject parent;
    @SuppressWarnings("unused")
    private final int index;
    private final String objectJson;
    private final String objectName;

    public CutCommand(GameObject obj) {
        this.original = obj;
        this.parent = obj.getParent();
        this.objectName = obj.Get_GameObjectName();

        // Compute index among siblings for undo
        if (parent != null) {
            this.index = parent.getChildren().indexOf(obj);
        } else if (Main.activeScene != null) {
            this.index = Main.activeScene.GetGameObjects().indexOf(obj);
        } else {
            this.index = -1;
        }

        // Serialize the object (including children and scripts) for clipboard
        Gson gson = new GsonBuilder()
                .registerTypeAdapter(engine.ScriptObject.class, new engine.ScriptObjectAdapter())
                .registerTypeAdapter(java.awt.Color.class, new ScriptObjectAdapter.ColorAdapter())
                .create();
        this.objectJson = gson.toJson(obj);
    }

    @Override
    public void execute() {
        // Store in clipboard
        Main.clipboardJson = objectJson;
        Main.clipboardIsCut = true;

        // Remove from scene
        if (Main.activeScene != null) {
            Main.activeScene.remove_GameObject(original);
        }
    }

    @Override
    public void undo() {
        if (Main.activeScene == null) return;

        // Deserialize and restore
        @SuppressWarnings("unused")
        com.google.gson.Gson gson = new com.google.gson.GsonBuilder()
                .registerTypeAdapter(engine.ScriptObject.class, new engine.ScriptObjectAdapter())
                .create();
        GameObject restored = new com.google.gson.GsonBuilder()
                .registerTypeAdapter(engine.ScriptObject.class, new engine.ScriptObjectAdapter())
                .create()
                .fromJson(Main.clipboardJson, engine.GameObject.class);

        // Restore parent-child relationships
        restoreParents(restored);

        // Re-add at the correct position
        if (parent != null) {
            // Find parent by name (it might be a different instance after undo)
            GameObject foundParent = Main.activeScene.findGameObject(parent.Get_GameObjectName());
            if (foundParent != null) {
                foundParent.addChild(restored);
            } else {
                Main.activeScene.GetGameObjects().add(restored);
                Main.activeScene.notifyListeners();
            }
        } else {
            Main.activeScene.GetGameObjects().add(restored);
            Main.activeScene.notifyListeners();
        }

        // Restore clipboard state
        Main.clipboardIsCut = true;
    }

    private void restoreParents(GameObject parent) {
        if (parent.getChildren() != null) {
            for (GameObject child : parent.getChildren()) {
                child.setParent(parent);
                restoreParents(child);
            }
        }
    }

    @Override
    public String getDescription() {
        return "Cut '" + objectName + "'";
    }
}