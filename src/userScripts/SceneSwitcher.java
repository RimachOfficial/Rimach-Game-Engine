package userScripts;

import engine.EditorHooks;
import components.UIColliderComponent;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;
import main.ConsolePanel;
import main.Main;
import engine.EngineContext;

/**
 * Scene Switcher — Scene Loading / Level Transition Demo
 * 
 * Demonstrates:
 *   - Loading a different scene file
 *   - Saving the current scene before transitioning
 *   - Triggering transitions via collision (e.g., level exit door)
 *   - Triggering transitions via button click (e.g., "Next Level")
 * 
 * DEMO 1: Load a new scene when the player overlaps this object (collision trigger)
 * DEMO 2: Load a new scene programmatically (can be called from a button)
 * DEMO 3: Save current scene before switching
 * DEMO 4: Visual indicator — draws as a "door" or "portal" shape
 * 
 * Setup Instructions:
 *   1. Create a GameObject named "Level Exit" or "SceneSwitcher"
 *   2. Attach this script and a UIColliderComponent to it
 *   3. Set the "targetScenePath" field to point to a scene file (e.g., "scenes/level2_scene.json")
 *   4. When the player overlaps this object, the scene will switch
 * 
 * Alternatively, attach this to a button's GameObject and call loadNextScene() from the button's onClick.
 */
public class SceneSwitcher implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    
    /** Path to the target scene file (relative to project root). */
    public String targetScenePath = "scenes/next_level_scene.json";
    
    /** Whether to save the current scene before switching. */
    public boolean saveBeforeSwitch = true;
    
    /** Whether to trigger on collision with the player. */
    public boolean triggerOnCollision = true;
    
    /** Name of the player GameObject to detect collision with. */
    public String playerObjectName = "Player";
    
    /** Color of the portal/exit visual. */
    public String portalHexColor = "#00FF88";

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient boolean hasTriggered = false;

    @Override
    public void Update(GameObject parent) {
        if (hasTriggered) return;

        // ---------------------------------------------------------------
        // DEMO 1: Trigger on collision with player
        // ---------------------------------------------------------------
        if (triggerOnCollision) {
            UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
            if (collider == null) return;

            GameObject player = GameObject.Find(playerObjectName);
            if (player != null && collider.getBoundingBox(parent).overlaps(collider.getBoundingBox(player))) {
                hasTriggered = true;
                ConsolePanel.writeLine("SceneSwitcher: Player entered '" + parent.Get_GameObjectName() + "' — switching scene...");
                loadNextScene();
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (hasTriggered) return;

        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();

        // ---------------------------------------------------------------
        // DEMO 4: Draw portal/exit visual
        // ---------------------------------------------------------------
        Color portalColor;
        try {
            portalColor = Color.decode(portalHexColor);
        } catch (NumberFormatException e) {
            portalColor = new Color(0, 255, 136);
        }

        // Draw a pulsing portal (two concentric ovals)
        float pulse = (float) Math.sin(System.currentTimeMillis() / 300.0) * 0.2f + 0.8f;
        int alpha = (int) (pulse * 200);

        // Outer glow
        g2.setColor(new Color(portalColor.getRed(), portalColor.getGreen(), portalColor.getBlue(), alpha / 2));
        g2.fillOval(x - 25, y - 25, 50, 50);

        // Inner core
        g2.setColor(new Color(portalColor.getRed(), portalColor.getGreen(), portalColor.getBlue(), alpha));
        g2.fillOval(x - 15, y - 15, 30, 30);

        // White center
        g2.setColor(new Color(255, 255, 255, alpha));
        g2.fillOval(x - 5, y - 5, 10, 10);

        // Label
        g2.setColor(Color.WHITE);
        g2.drawString("EXIT", x - 12, y - 30);
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Loads the target scene.
     * Can be called from another script via SendMessage or directly.
     * 
     * DEMO 1 & 2: Scene loading.
     */
    public void loadNextScene() {
        if (targetScenePath == null || targetScenePath.isEmpty()) {
            ConsolePanel.writeLine("SceneSwitcher: No target scene path specified!");
            return;
        }

        // ---------------------------------------------------------------
        // DEMO 3: Save current scene before switching
        // ---------------------------------------------------------------
        if (saveBeforeSwitch && EngineContext.getActiveScene() != null) {
            String currentPath = EngineContext.getActiveScene().getFilePath();
            if (currentPath != null && !currentPath.isEmpty()) {
                EngineContext.getActiveScene().saveScene(currentPath);
                ConsolePanel.writeLine("SceneSwitcher: Saved current scene to '" + currentPath + "'.");
            } else {
                // No file path — save to a default location
                EngineContext.getActiveScene().saveScene("scenes/autosave_before_switch_scene.json");
                ConsolePanel.writeLine("SceneSwitcher: Auto-saved current scene.");
            }
        }

        // Load the target scene
        ConsolePanel.writeLine("SceneSwitcher: Loading scene '" + targetScenePath + "'...");
        Scene loadedScene = Scene.loadScene(targetScenePath);

        if (loadedScene != null) {
            // Update EngineContext with the new scene
            engine.EngineContext.initialize(engine.EngineContext.getCollisionSystem(), loadedScene);
            
            // Refresh editor panels only when running inside the editor.
            // Guarded with EditorHooks so a standalone JVM never initializes
            // main.Main (which can deadlock against Swing's AWTTreeLock).
            if (EditorHooks.isEditorActive()) {
                try {
                    if (Main.objpl != null) {
                        Main.objpl.RefreshList();
                    }
                    if (Main.pwp != null) {
                        Main.pwp.showObject(null);
                    }
                    if (Main.editorPanel != null) {
                        Main.editorPanel.markDirty();
                        Main.editorPanel.repaint();
                    }
                } catch (Exception ignored) {
                    // Silently skip — we're in standalone mode without editor classes
                }
            }

            ConsolePanel.writeLine("SceneSwitcher: Scene loaded successfully!");
        } else {
            ConsolePanel.writeLine("SceneSwitcher: FAILED to load scene '" + targetScenePath + "'.");
            hasTriggered = false; // Allow retry
        }
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 2; }
}