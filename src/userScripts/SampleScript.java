package userScripts;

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
    // LIFEcustomLabel.textCYCLE METHODS
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // Example: Move the object to the right continuously
        parent.setGameObject_XPos(parent.getGameObject_XPos() + speed);
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Example: Draw custom text above the GameObject
        g2.setColor(java.awt.Color.GREEN);
        g2.drawString(message, parent.getGameObject_XPos(), parent.getGameObject_YPos() - 20);
    }
}