package engine.commands;

import engine.GameObject;

/**
 * Command to rename a GameObject.
 * Stores both old and new names for undo/redo.
 */
public class RenameObjectCommand implements Command {

    private final GameObject obj;
    private final String oldName;
    private final String newName;

    public RenameObjectCommand(GameObject obj, String oldName, String newName) {
        this.obj = obj;
        this.oldName = oldName;
        this.newName = newName;
    }

    @Override
    public void execute() {
        obj.Set_GameObjectName(newName);
    }

    @Override
    public void undo() {
        obj.Set_GameObjectName(oldName);
    }

    @Override
    public String getDescription() {
        return "Rename '" + oldName + "' to '" + newName + "'";
    }
}