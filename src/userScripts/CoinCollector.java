package userScripts;

import components.SFXPlayerComponent;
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
import engine.EngineContext;
import main.ConsolePanel;

/**
 * Coin Collector Demo Script
 * 
 * Demonstrates:
 *   - Movement using engine CollisionSystem.moveAndCollide()
 *   - Overlap detection via CollisionSystem.getOverlapping()
 *   - GameObject.Find() to locate objects by name
 *   - Console logging
 */
public class CoinCollector implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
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
    public void FixedUpdate(GameObject parent) {
        // ---------------------------------------------------------------
        // COLLISION & PHYSICS — runs in FixedUpdate before Update
        // ---------------------------------------------------------------

        // ---------------------------------------------------------------
        // INPUT: Arrow key movement using CollisionSystem
        // ---------------------------------------------------------------
        InputManager input = InputManager.getCurrent();
        if (input == null) return;

        engine.CollisionSystem cs = EngineContext.getCollisionSystem();

        int dx = 0, dy = 0;
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_LEFT) || input.isKeyDown(java.awt.event.KeyEvent.VK_A)) dx = -speed;
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_RIGHT) || input.isKeyDown(java.awt.event.KeyEvent.VK_D)) dx = speed;
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_UP) || input.isKeyDown(java.awt.event.KeyEvent.VK_W)) dy = -speed;
        if (input.isKeyDown(java.awt.event.KeyEvent.VK_DOWN) || input.isKeyDown(java.awt.event.KeyEvent.VK_S)) dy = speed;

        if (dx != 0 || dy != 0) {
            if (cs != null) {
                cs.moveAndCollide(parent, dx, dy);
            } else {
                parent.setGameObject_XPos(parent.getGameObject_XPos() + dx);
                parent.setGameObject_YPos(parent.getGameObject_YPos() + dy);
            }
        }

        // ---------------------------------------------------------------
        // Overlap detection for coin collection (via CollisionSystem)
        // ---------------------------------------------------------------
        if (cs != null) {
            List<GameObject> overlapping = cs.getOverlapping(parent);
            for (GameObject other : overlapping) {
                if (other == parent) continue;
                String otherName = other.Get_GameObjectName();
                if (otherName != null && otherName.startsWith("Coin ")) {
                    collectCoin(other, parent);
                }
            }
        }
    }

    @Override
    public void Update(GameObject parent) {
        // Demo: Get components and find coins (non-physics logic)
        if (!coinsFound) {
            ArrayList<ScriptObject> allScripts = parent.GetComponents(ScriptObject.class);
            ConsolePanel.writeLine("CoinCollector: Player has " + allScripts.size() + " script(s) attached.");
            for (ScriptObject s : allScripts) {
                ConsolePanel.writeLine("  - " + s.getClass().getSimpleName());
            }
            coinsFound = true;
        }

        // Refresh coin list periodically
        if (coinList.isEmpty() || updateCount % 10 == 0) {
            coinList.clear();
            for (int i = 1; i <= 3; i++) {
                GameObject coin = GameObject.Find("Coin " + i);
                if (coin != null) coinList.add(coin);
            }
        }
        updateCount++;
    }

    private void collectCoin(GameObject coin, GameObject player) {
        int newX = MathUtils.randomRangeInt(100, 600);
        int newY = MathUtils.randomRangeInt(80, 450);
        coin.setGameObject_XPos(newX);
        coin.setGameObject_YPos(newY);

        score++;
        ScreenShake.shake(screenShakeIntencity, screenShakeDuration);

        if (scoreLabel != null) {
            scoreLabel.targetText = "Score: " + score;
            scoreLabel.text = scoreLabel.targetText;
        }

        // Trigger SFX from attached SFXPlayerComponent (if any)
        SFXPlayerComponent sfx = player.GetComponent(SFXPlayerComponent.class);
        if (sfx != null) {
            sfx.trigger = true;
        }

        ConsolePanel.writeLine(collectedMessage + " → Score is now " + score);

        UIShapeComponent coinShape = coin.GetComponent(UIShapeComponent.class);
        if (coinShape != null) {
            ConsolePanel.writeLine("  (Coin shape: " + (coinShape.isOval ? "oval" : "rectangle") + ", color=" + coinShape.hexColor + ")");
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        g2.setColor(Color.WHITE);
        g2.drawString("Player [" + score + "]", parent.getGameObject_XPos() - 15, parent.getGameObject_YPos() - 25);
    }

    @Override
    public int getExecutionOrder() { return -10; }

    @Override
    public int getRenderOrder() { return 5; }
}