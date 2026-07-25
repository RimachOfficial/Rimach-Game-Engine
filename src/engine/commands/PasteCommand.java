package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import java.awt.Color;
import main.Main;

public class PasteCommand implements Command {

    /**
     * Recursively attaches FollowParentTransform to all children of the given obj.
     */
    private void attachFollowToAllChildren(GameObject obj) {
        for (GameObject child : obj.getChildren()) {
            Scene.attachFollowParentTransform(child);
            attachFollowToAllChildren(child);
        }
    }

    private final Scene scene;
    private final GameObject parent;
    private final boolean asChild;
    private final int offsetX;
    private final int offsetY;

    private GameObject pastedObject;
    private String clipboardJson;

    public PasteCommand(Scene scene, GameObject parent, boolean asChild, int offsetX, int offsetY) {
        this.scene = scene;
        this.parent = parent;
        this.asChild = asChild;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }

    @Override
    public void execute() {
        if (Main.clipboardJson == null || Main.clipboardJson.isEmpty()) return;

        // Keep a copy of the clipboard JSON for redo
        this.clipboardJson = Main.clipboardJson;

        Gson gson = new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .registerTypeAdapter(Color.class, new ScriptObjectAdapter.ColorAdapter())
                .create();

        GameObject pasted = gson.fromJson(this.clipboardJson, GameObject.class);

        // Apply offset using the passed values (not hard-coded)
        offsetAllObjects(pasted, offsetX, offsetY);
        resolveChildNames(pasted);

        // Determine target parent
        GameObject targetParent = null;
        if (asChild) {
            targetParent = parent;
        } else {
            if (parent != null) {
                targetParent = parent.getParent();
            }
        }

        scene.Add_GameObjects(pasted, targetParent);
        attachFollowToAllChildren(pasted);
        scene.setSelectedObject(pasted);

        // Store for undo
        this.pastedObject = pasted;
    }

    @Override
    public void undo() {
        if (pastedObject != null && scene != null) {
            scene.remove_GameObject(pastedObject);
            if (scene.getSelectedObject() == pastedObject) {
                scene.setSelectedObject(null);
            }
        }
    }

    private void offsetAllObjects(GameObject obj, int dx, int dy) {
        obj.setGameObject_XPos(obj.getGameObject_XPos() + dx);
        obj.setGameObject_YPos(obj.getGameObject_YPos() + dy);
        for (GameObject child : obj.getChildren()) {
            offsetAllObjects(child, dx, dy);
        }
    }

    private void resolveChildNames(GameObject parent) {
        if (Main.activeScene == null) return;
        for (GameObject child : parent.getChildren()) {
            String baseName = child.Get_GameObjectName();
            String resolvedName = baseName;
            int index = 1;
            while (Main.activeScene.isNameTaken(resolvedName)) {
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
            resolveChildNames(child);
        }
    }

    @Override
    public String getDescription() {
        return "Paste";
    }
}