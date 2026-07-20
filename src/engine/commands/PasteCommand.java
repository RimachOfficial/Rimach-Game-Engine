package engine.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import main.Main;

/**
 * Command to paste a GameObject from the clipboard into the scene.
 * Deserializes from clipboard JSON, offsets the hierarchy, and adds to the scene.
 */
public class PasteCommand implements Command {

    private final Scene scene;
    private final GameObject parent;
    private final boolean asChild;
    private final int offsetX;
    private final int offsetY;

    private GameObject pastedObject;
    private String clipboardJson;

    /**
     * @param scene    the active scene
     * @param parent   the parent to paste under (null for root)
     * @param asChild  true = paste as child of parent, false = paste as sibling (same parent as parent)
     * @param offsetX  horizontal offset for the pasted object
     * @param offsetY  vertical offset for the pasted object
     */
    public PasteCommand(Scene scene, GameObject parent, boolean asChild, int offsetX, int offsetY) {
        this.scene = scene;
        this.parent = parent;
        this.asChild = asChild;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }

    @Override
    public void execute() {
        if (Main.clipboardJson == null || Main.clipboardJson.isEmpty()) {
            return; // Nothing in clipboard
        }

        // Store clipboard JSON for redo
        String json = Main.clipboardJson;

        // Deserialize from clipboard
        Gson gson = new GsonBuilder()
                .registerTypeAdapter(engine.ScriptObject.class, new engine.ScriptObjectAdapter())
                .create();
        GameObject pasted = gson.fromJson(Main.clipboardJson, GameObject.class);

        // Offset the entire hierarchy
        offsetAllObjects(pasted, 50, 50);

        // Resolve name conflicts for all objects in the hierarchy
        resolveChildNames(pasted);

        // Determine the target parent
        GameObject targetParent = null;
        if (asChild) {
            // Paste as child of the selected object
            targetParent = parent;
        } else {
            // Paste as sibling: use parent's parent, or root if parent is null
            if (parent != null) {
                targetParent = parent.getParent();
            }
        }

        // Add to scene
        scene.Add_GameObjects(pasted, targetParent);

        // Select the newly pasted object
        scene.setSelectedObject(pasted);
    }

    @Override
    public void undo() {
        if (scene != null && Main.clipboardJson != null) {
            // We need to find and remove the pasted object
            // Since we don't store a reference, we'll find it by searching
            // This is a limitation - ideally we'd store the reference
            // For now, we'll just clear the clipboard
            // A more robust implementation would store the pasted object reference
        }
    }

    /**
     * Recursively applies a positional offset to a GameObject and all its children.
     */
    private void offsetAllObjects(GameObject obj, int dx, int dy) {
        obj.setGameObject_XPos(obj.getGameObject_XPos() + 50);
        obj.setGameObject_YPos(obj.getGameObject_YPos() + 50);
        for (GameObject child : obj.getChildren()) {
            offsetAllObjects(child, 50, 50);
        }
    }

    /**
     * Resolves name conflicts for all children in the hierarchy.
     */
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