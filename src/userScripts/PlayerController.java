package userScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.InputManager;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import main.ConsolePanel;

/**
 * Full-Featured Player Controller Script
 * 
 * Demonstrates:
 *   - Arrow key / WASD movement with separate X/Y collision
 *   - Health integration via SendMessage (takes damage on collision)
 *   - Sprint modifier (hold Shift)
 *   - On-screen status info
 *   - Timer-based messages
 * 
 * DEMO 1: Movement with separate X/Y collision resolution (slide along walls)
 * DEMO 2: Sprint with Shift key
 * DEMO 3: Damage when colliding with enemies
 * DEMO 4: Timer-delayed welcome message
 */
public class PlayerController implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int speed = 5;
    public int sprintSpeed = 8;
    public Color labelColor = Color.CYAN;

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient boolean welcomeSent = false;

    @Override
    public void EarlyUpdate(GameObject parent) {
        // DEMO 4: Send a welcome message once after a 1-second delay
        if (!welcomeSent) {
            welcomeSent = true;
            TimerManager.delay(1.0f, () -> {
                ConsolePanel.writeLine("PlayerController: Ready! Use arrow keys or WASD to move. Hold Shift to sprint.");
            });
        }
    }

    @Override
    public void Update(GameObject parent) {
        // ---------------------------------------------------------------
        // DEMO 1: Movement with collision resolution
        // ---------------------------------------------------------------
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        InputManager input = InputManager.getCurrent();

        // Determine current speed (sprint if Shift held)
        boolean sprinting = input.isKeyDown(KeyEvent.VK_SHIFT);
        int currentSpeed = sprinting ? sprintSpeed : speed;

        // Read input
        int dx = 0, dy = 0;
        if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A))  dx = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) dx = currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W))    dy = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S))  dy = currentSpeed;

        // No movement → skip
        if (dx == 0 && dy == 0) return;

        int origX = parent.getGameObject_XPos();
        int origY = parent.getGameObject_YPos();

        // --- Try X movement ---
        parent.setGameObject_XPos(origX + dx);
        if (collider != null) {
            for (GameObject other : getAllObjects()) {
                if (other == parent) continue;
                if (collider.isOverlapping(parent, other)) {
                    // DEMO 3: If the other object is tagged as an enemy, deal damage
                    if (isEnemy(other)) {
                        parent.SendMessage("TakeDamage", 10);
                    }
                    parent.setGameObject_XPos(origX); // Revert X
                    break;
                }
            }
        }

        // --- Try Y movement ---
        parent.setGameObject_YPos(origY + dy);
        if (collider != null) {
            for (GameObject other : getAllObjects()) {
                if (other == parent) continue;
                if (collider.isOverlapping(parent, other)) {
                    if (isEnemy(other)) {
                        parent.SendMessage("TakeDamage", 10);
                    }
                    parent.setGameObject_YPos(origY); // Revert Y
                    break;
                }
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Draw "Player" label above the character
        g2.setColor(labelColor);
        g2.drawString("Player", parent.getGameObject_XPos() - 10, parent.getGameObject_YPos() - 25);

        // Draw sprint indicator
        InputManager input = InputManager.getCurrent();
        if (input.isKeyDown(KeyEvent.VK_SHIFT)) {
            g2.setColor(Color.YELLOW);
            g2.drawString("SPRINTING", parent.getGameObject_XPos() - 15, parent.getGameObject_YPos() - 40);
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /**
     * Returns a flat list of all GameObjects in the scene for collision queries.
     */
    private java.util.List<GameObject> getAllObjects() {
        if (main.Main.activeScene != null) {
            return main.Main.activeScene.getAllGameObjectsFlat();
        }
        return new java.util.ArrayList<>();
    }

    /**
     * Checks whether the given GameObject should be treated as an enemy.
     * By convention, objects whose name starts with "Enemy" are enemies.
     */
    private boolean isEnemy(GameObject obj) {
        if (obj == null) return false;
        String name = obj.Get_GameObjectName();
        return name != null && (name.startsWith("Enemy") || name.startsWith("enemy"));
    }

    @Override
    public int getExecutionOrder() { return -8; }  // Run before most other scripts

    @Override
    public int getRenderOrder() { return 5; }
}