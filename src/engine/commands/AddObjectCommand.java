package engine.commands;

import engine.GameObject;
import main.Main;

/**
 * Command to add a new GameObject to the active scene.
 * Undo removes the object from the scene.
 */
public class AddObjectCommand implements Command {

    private final GameObject obj;
    private final GameObject parent;

    /**
     * @param obj    the new GameObject to add
     * @param parent the parent GameObject, or null to add at root level
     */
    public AddObjectCommand(GameObject obj, GameObject parent) {
        this.obj = obj;
        this.parent = parent;
    }

    @Override
    public void execute() {
        if (Main.activeScene != null) {
            Main.activeScene.Add_GameObjects(obj, parent);
        }
    }

    @Override
    public void undo() {
        if (Main.activeScene != null) {
            Main.activeScene.remove_GameObject(obj);
        }
    }

    @Override
    public String getDescription() {
        return "Add '" + obj.Get_GameObjectName() + "'";
    }
}