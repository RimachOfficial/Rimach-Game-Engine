package engine.commands;

import engine.GameObject;

/**
 * Command to mark a GameObject keep-on-load (it survives scene loads) or not.
 * Stores the old value for undo/redo.
 */
public class SetKeepOnLoadCommand implements Command {

    private final GameObject obj;
    private final boolean oldValue;
    private final boolean newValue;

    public SetKeepOnLoadCommand(GameObject obj, boolean keep) {
        this.obj = obj;
        this.oldValue = obj.isKeepOnLoad();
        this.newValue = keep;
    }

    @Override
    public void execute() {
        obj.setKeepOnLoad(newValue);
    }

    @Override
    public void undo() {
        obj.setKeepOnLoad(oldValue);
    }

    @Override
    public String getDescription() {
        return (newValue ? "Keep '" : "Stop keeping '") + obj.Get_GameObjectName() + "' on load";
    }
}
