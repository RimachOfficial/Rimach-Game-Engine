package engine.commands;

import engine.GameObject;

/**
 * Command to move a GameObject to a new position.
 * Stores both old and new coordinates for undo/redo.
 */
public class MoveObjectCommand implements Command {

    private final GameObject obj;
    private final int oldX;
    private final int oldY;
    private final int newX;
    private final int newY;

    public MoveObjectCommand(GameObject obj, int oldX, int oldY, int newX, int newY) {
        this.obj = obj;
        this.oldX = oldX;
        this.oldY = oldY;
        this.newX = newX;
        this.newY = newY;
    }

    @Override
    public void execute() {
        obj.setGameObject_XPos(newX);
        obj.setGameObject_YPos(newY);
    }

    @Override
    public void undo() {
        obj.setGameObject_XPos(oldX);
        obj.setGameObject_YPos(oldY);
    }

    @Override
    public String getDescription() {
        return "Move '" + obj.Get_GameObjectName() + "' to (" + newX + ", " + newY + ")";
    }
}