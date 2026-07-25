package engine.commands;

import engine.EngineContext;
import engine.GameObject;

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
        if (EngineContext.getActiveScene() != null) {
            EngineContext.getActiveScene().Add_GameObjects(obj, parent);
        }
    }

    @Override
    public void undo() {
        if (EngineContext.getActiveScene() != null) {
            EngineContext.getActiveScene().remove_GameObject(obj);
        }
    }

    @Override
    public String getDescription() {
        return "Add '" + obj.Get_GameObjectName() + "'";
    }
}