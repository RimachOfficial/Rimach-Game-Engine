package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import engine.scene.HierarchyUtils;
import engine.scene.NameResolver;
import java.awt.Color;
import main.Main;

public class PasteCommand implements Command {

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

        Gson gson = ScriptObjectAdapter.createGson();

        GameObject pasted = gson.fromJson(this.clipboardJson, GameObject.class);

        // Apply offset using the passed values (not hard-coded)
        offsetAllObjects(pasted, offsetX, offsetY);
        NameResolver.resolveChildNames(pasted, scene);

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
        HierarchyUtils.attachFollowToAllChildren(pasted);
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


    @Override
    public String getDescription() {
        return "Paste";
    }
}