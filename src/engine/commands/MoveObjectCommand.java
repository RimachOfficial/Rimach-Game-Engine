package engine.commands;

import engine.GameObject;

/**
 * Command to move a GameObject to a new position.
 * Stores both old and new coordinates for undo/redo.
 * <p>
 * Children are moved during editor drag via EditorPanel's moveChildrenBy(),
 * so this command only needs to handle the parent position.
 * After execution/undo, it recalculates FollowParentTransform offsets
 * so the hierarchy stays consistent.
 * </p>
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
        // Recalculate FollowParentTransform offset for this object and all children
        recalculateFollowOffset(obj);
        recalculateChildFollowOffsets(obj);
    }

    @Override
    public void undo() {
        obj.setGameObject_XPos(oldX);
        obj.setGameObject_YPos(oldY);
        // Recalculate FollowParentTransform offset for this object and all children
        recalculateFollowOffset(obj);
        recalculateChildFollowOffsets(obj);
    }

    /**
     * If the given GameObject has a FollowParentTransform component,
     * recalculates its offset so it maintains the current world position
     * relative to its parent.
     */
    private void recalculateFollowOffset(GameObject go) {
        if (go == null) return;
        components.FollowParentTransform follow = go.GetComponent(components.FollowParentTransform.class);
        if (follow != null) {
            follow.recalculateOffset(go);
        }
    }

    /**
     * Recursively recalculates FollowParentTransform offsets for all children.
     */
    private void recalculateChildFollowOffsets(GameObject parent) {
        if (parent.getChildren() == null) return;
        for (GameObject child : parent.getChildren()) {
            recalculateFollowOffset(child);
            recalculateChildFollowOffsets(child);
        }
    }

    @Override
    public String getDescription() {
        return "Move '" + obj.Get_GameObjectName() + "' to (" + newX + ", " + newY + ")";
    }
}