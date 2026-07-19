package userScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;

/**
 * Welcome to the Rimach Engine Scripting System!
 * 
 * - Attach this script to any GameObject via the Inspector.
 * - Any 'public' variable you create will automatically show up in the Editor UI.
 * - 'Update' runs continuously while the game is playing.
 * - 'Render' allows you to draw custom graphics directly to the screen.
 * 
 * Collision Detection:
 * - Attach a UIColliderComponent to this object and the target object.
 * - Use isOverlapping() to check for collisions before moving.
 */
public class SampleScript implements ScriptObject {
    
    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    // These will automatically appear in your Properties Window Panel
    public String message = "Hello World";
    public int speed = 10;
    
    // Variables marked as 'private' or 'transient' will NOT show up in the Inspector
    private int internalTimer = 0;

    // ==========================================
    // LIFECYCLE METHODS
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // --- Collision-aware movement example ---
        // Retrieve this object's collider component
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        
        // Calculate the next position
        int nextX = parent.getGameObject_XPos() + speed;
        
        // Check if moving would cause a collision
        boolean canMove = true;
        if (collider != null) {
            // Temporarily move to the next position and check all other objects
            parent.setGameObject_XPos(nextX);
            
            for (GameObject other : getSceneObjects(parent)) {
                if (other == parent) continue;
                if (collider.isOverlapping(parent, other)) {
                    canMove = false;
                    break;
                }
            }
            
            // Revert if blocked, keep the new position if clear
            if (!canMove) {
                parent.setGameObject_XPos(parent.getGameObject_XPos() - speed);
            }
        } else {
            // No collider attached — move freely
            parent.setGameObject_XPos(nextX);
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Example: Draw custom text above the GameObject
        g2.setColor(java.awt.Color.GREEN);
        g2.drawString(message, parent.getGameObject_XPos(), parent.getGameObject_YPos() - 20);
        
        // Draw collision state indicator
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        if (collider != null) {
            boolean blocked = false;
            for (GameObject other : getSceneObjects(parent)) {
                if (other != parent && collider.isOverlapping(parent, other)) {
                    blocked = true;
                    break;
                }
            }
            g2.setColor(blocked ? java.awt.Color.RED : java.awt.Color.GREEN);
            g2.drawString(blocked ? "BLOCKED" : "CLEAR", 
                parent.getGameObject_XPos(), parent.getGameObject_YPos() - 35);
        }
    }
    
    /**
     * Helper to retrieve all GameObjects in the active scene.
     */
    private java.util.List<GameObject> getSceneObjects(GameObject parent) {
        if (main.Main.activeScene != null) {
            return main.Main.activeScene.GetGameObjects();
        }
        return new java.util.ArrayList<>();
    }
}