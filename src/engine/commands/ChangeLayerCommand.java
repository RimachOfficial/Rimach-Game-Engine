package engine.commands;

import engine.GameObject;

/**
 * Command to change the render layer (Z-index) of a GameObject.
 * Stores both old and new layers for undo/redo.
 */
public class ChangeLayerCommand implements Command {

    private final GameObject obj;
    private final int oldLayer;
    private final int newLayer;

    public ChangeLayerCommand(GameObject obj, int oldLayer, int newLayer) {
        this.obj = obj;
        this.oldLayer = oldLayer;
        this.newLayer = newLayer;
    }

    @Override
    public void execute() {
        obj.setRenderLayer(newLayer);
    }

    @Override
    public void undo() {
        obj.setRenderLayer(oldLayer);
    }

    @Override
    public String getDescription() {
        return "Change '" + obj.Get_GameObjectName() + "' layer to " + newLayer;
    }
}