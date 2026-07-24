package userScripts;

import components.UIColliderComponent;
import components.UILabelComponent;
import components.UIShapeComponent;
import engine.GameObject;
import engine.InputManager;
import engine.MathUtils;
import engine.ScreenShake;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import main.ConsolePanel;

/**
 * Coin Collector Demo Script
 * 
 * Demonstrates the full new API:
 *   - parent.GetComponent(UIColliderComponent.class)     → single component lookup
 *   - parent.GetComponents(ScriptObject.class)             → multi-component lookup
 *   - GameObject.Find("Coin 1")                            → find an object by name
 *   - GameObject.FindComponent("Score Display", UILabelComponent.class) → find component on another object
 *   - collider.isOverlapping(parent, other)                → collision detection
 *   - ConsolePanel.writeLine()                             → engine console logging
 */
public class CoinCollector implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (visible in editor)
    // ==========================================
    public int speed = 5;
    public int score = 0;
    public String collectedMessage = "Coin Collected!";
    public float screenShakeIntencity;
    public float screenShakeDuration;
    public UILabelComponent scoreLabel;
    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private List<GameObject> coinList = new ArrayList<>();
    private boolean coinsFound = false;
    private int updateCount = 0;

    @Override
    public void Update(GameObject parent) {
        // ---------------------------------------------------------------
        // DEMO 1: parent.GetComponent() — Get a specific component on self
        // ---------------------------------------------------------------
        UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        if (collider == null) {
            // No collider attached — can't do collision checks
            return;
        }

        // ---------------------------------------------------------------
        // DEMO 2: parent.GetComponents() — List ALL scripts attached to self
        // ---------------------------------------------------------------
        // Run this once to log how many components we have
        if (!coinsFound) {
            ArrayList<ScriptObject> allScripts = parent.GetComponents(ScriptObject.class);
            ConsolePanel.writeLine("CoinCollector: Player has " + allScripts.size() + " script(s) attached.");
            for (ScriptObject s : allScripts) {
                ConsolePanel.writeLine("  - " + s.getClass().getSimpleName());
            }
            coinsFound = true;
        }

        // ---------------------------------------------------------------
        // DEMO 3: GameObject.Find() — Find coin objects by name
        // ---------------------------------------------------------------
        // Refresh the coin list every few frames so newly added coins work
        if (coinList.isEmpty() || updateCount % 10 == 0) {
            coinList.clear();
            // Try to find all three coins
            for (int i = 1; i <= 3; i++) {
                GameObject coin = GameObject.Find("Coin " + i);
                if (coin != null) {
                    coinList.add(coin);
                }
            }
        }
        updateCount++;

        // ---------------------------------------------------------------
        // INPUT: Arrow key movement (entity collision resolved by UIColliderComponent)
        // ---------------------------------------------------------------
        InputManager input = InputManager.getCurrent();
        int dx = 0, dy = 0;

        if (input.isKeyDown(java.awt.event.KeyEvent.VK_LEFT) || input.isKeyDown(java.awt.event.KeyEvent.VK_A)) {
            dx = -speed;
        }
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_RIGHT) || input.isKeyDown(java.awt.event.KeyEvent.VK_D)) {
            dx = speed;
        }
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_UP) || input.isKeyDown(java.awt.event.KeyEvent.VK_W)) {
            dy = -speed;
        }
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_DOWN) || input.isKeyDown(java.awt.event.KeyEvent.VK_S)) {
            dy = speed;
        }

        // Apply movement — UIColliderComponent (order +10) will resolve entity-vs-entity
        // and tilemap collisions with per-axis slide, so we just move freely here.
        parent.setGameObject_XPos(parent.getGameObject_XPos() + dx);
        parent.setGameObject_YPos(parent.getGameObject_YPos() + dy);

        // Check coin overlaps (collectible objects named "Coin N")
        for (GameObject other : getSceneObjects(parent)) {
            if (other == parent) continue;
            if (collider.isOverlapping(parent, other)) {
                String otherName = other.Get_GameObjectName();
                if (otherName != null && otherName.startsWith("Coin ")) {
                    collectCoin(other, parent, scoreLabel);
                }
            }
        }
    }

    /**
     * Called when the player overlaps a coin.
     * Teleports the coin to a random position and increments the score.
     */
    private void collectCoin(GameObject coin, GameObject player, UILabelComponent scoreLabel) {
        // Teleport the coin to a random position (within reasonable bounds)
        int newX = MathUtils.randomRangeInt(100, 600);
        int newY = MathUtils.randomRangeInt(80, 450);
        coin.setGameObject_XPos(newX);
        coin.setGameObject_YPos(newY);

        // Increment the score
        score++;

        ScreenShake.shake(screenShakeIntencity, screenShakeDuration);

        // Update the score label
        if (scoreLabel != null) {
            scoreLabel.targetText = "Score: " + score;
            scoreLabel.text = scoreLabel.targetText; // Render() draws from 'text', not 'targetText'
        }

        // Log to the console
        ConsolePanel.writeLine(collectedMessage + " → Score is now " + score);

        // Demo 5: Show that GetComponent works on the coin too
        UIShapeComponent coinShape = coin.GetComponent(UIShapeComponent.class);
        if (coinShape != null) {
            ConsolePanel.writeLine("  (Coin shape: " + (coinShape.isOval ? "oval" : "rectangle") + ", color=" + coinShape.hexColor + ")");
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Draw player label
        g2.setColor(Color.WHITE);
        g2.drawString("Player [" + score + "]", parent.getGameObject_XPos() - 15, parent.getGameObject_YPos() - 25);
    }

    /**
     * Helper to retrieve all GameObjects in the active scene.
     */
    private List<GameObject> getSceneObjects(GameObject parent) {
        if (main.Main.activeScene != null) {
            return main.Main.activeScene.getAllGameObjectsFlat();
        }
        return new java.util.ArrayList<>();
    }

    // Lower execution order = runs before most other scripts
    @Override
    public int getExecutionOrder() { return -10; }

    @Override
    public int getRenderOrder() { return 5; }
}