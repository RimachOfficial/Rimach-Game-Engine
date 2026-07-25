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
 * - Attach a UIColliderComponent for automatic tilemap and entity collision.
 * - Entity-entity collision is resolved by the engine's CollisionSystem
 *   using a spatial grid for efficiency. No per-script collision loops needed.
 * - Use isOverlapping() to detect overlaps (read-only) for triggers/damage.
 */
public class SampleScript implements ScriptObject {
    
    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    // These will automatically appear in your Properties Window Panel
    public String message = "Hello World";
    public int speed = 10;
    
    // Variables marked as 'private' or 'transient' will NOT show up in the Inspector
    //private int internalTimer = 0;

    // ==========================================
    // LIFECYCLE METHODS
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // --- Free movement — collision is resolved by the engine ---
        // UIColliderComponent handles tilemap collision in its own Update().
        // The engine's CollisionSystem handles entity-entity collision
        // via spatial grid after all scripts have run.
        //
        // So scripts just move freely!
        parent.setGameObject_XPos(parent.getGameObject_XPos() + speed);
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Example: Draw custom text above the GameObject
        g2.setColor(java.awt.Color.GREEN);
        g2.drawString(message, parent.getGameObject_XPos(), parent.getGameObject_YPos() - 20);
    }
    
    /**
     * Helper to retrieve all GameObjects in the active scene.
     */
    private java.util.List<GameObject> getSceneObjects(GameObject parent) {
        engine.Scene scene = engine.EngineContext.getActiveScene();
        if (scene != null) {
            return scene.getAllGameObjectsFlat();
        }
        return new java.util.ArrayList<>();
    }
}