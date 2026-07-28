package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.util.List;
import main.ConsolePanel;

/**
 * Full-Featured Player Controller Script
 * 
 * Demonstrates:
 *   - Arrow key / WASD movement using engine CollisionSystem.moveAndCollide()
 *   - Overlap detection via CollisionSystem.getOverlapping()
 *   - Sprint modifier (hold Shift)
 *   - On-screen status info
 *   - Timer-based messages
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
        if (!welcomeSent) {
            welcomeSent = true;
            TimerManager.delay(1.0f, () -> {
                ConsolePanel.writeLine("PlayerController: Ready! Use arrow keys or WASD to move. Hold Shift to sprint.");
            });
        }
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // ---------------------------------------------------------------
        // COLLISION & PHYSICS — runs in FixedUpdate before Update
        // ---------------------------------------------------------------
        InputManager input = InputManager.getCurrent();
        if (input == null) return;

        // Determine current speed (sprint if Shift held)
        boolean sprinting = input.isKeyDown(KeyEvent.VK_SHIFT);
        int currentSpeed = sprinting ? sprintSpeed : speed;

        // Read input
        int dx = 0, dy = 0;
        if (input.isKeyDown(KeyEvent.VK_LEFT) || input.isKeyDown(KeyEvent.VK_A))  dx = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_RIGHT) || input.isKeyDown(KeyEvent.VK_D)) dx = currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_UP) || input.isKeyDown(KeyEvent.VK_W))    dy = -currentSpeed;
        if (input.isKeyDown(KeyEvent.VK_DOWN) || input.isKeyDown(KeyEvent.VK_S))  dy = currentSpeed;

        if (dx == 0 && dy == 0) return;

        // Move with per-axis slide against tilemap and entities — handled by engine
        engine.CollisionSystem cs = EngineContext.getCollisionSystem();
        if (cs != null) {
            cs.moveAndCollide(parent, dx, dy);

            // Detect overlapping objects for damage/triggers (read-only)
            List<GameObject> overlapping = cs.getOverlapping(parent);
            for (GameObject other : overlapping) {
                if (other == parent) continue;
                if (isEnemy(other)) {
                    parent.SendMessage("TakeDamage", 10);
                }
            }
        } else {
            // Fallback if no collision system: move directly
            parent.setGameObject_XPos(parent.getGameObject_XPos() + dx);
            parent.setGameObject_YPos(parent.getGameObject_YPos() + dy);
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Gameplay logic — collision is handled in FixedUpdate
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // === Send the final calculated position to the server ===
        engine.net.ClientNetworkManager cm = engine.EngineContext.getClientNetwork();
        if (cm != null && cm.isConnected()) {
            InputManager input = InputManager.getCurrent();
            if (input != null) {
                cm.sendClientInput(
                    parent.getGameObject_XPos(),
                    parent.getGameObject_YPos(),
                    input.getKeyMask(),
                    input.getMouseMask(),
                    input.getMouseX(),
                    input.getMouseY()
                );
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        g2.setColor(labelColor);
        g2.drawString("Player", parent.getGameObject_XPos() - 10, parent.getGameObject_YPos() - 25);

        InputManager input = InputManager.getCurrent();
        if (input != null && input.isKeyDown(KeyEvent.VK_SHIFT)) {
            g2.setColor(Color.YELLOW);
            g2.drawString("SPRINTING", parent.getGameObject_XPos() - 15, parent.getGameObject_YPos() - 40);
        }
    }

    /**
     * Checks whether the given GameObject should be treated as an enemy.
     */
    private boolean isEnemy(GameObject obj) {
        if (obj == null) return false;
        String name = obj.Get_GameObjectName();
        return name != null && (name.startsWith("Enemy") || name.startsWith("enemy"));
    }

    @Override
    public int getExecutionOrder() { return -8; }

    @Override
    public int getRenderOrder() { return 5; }
}