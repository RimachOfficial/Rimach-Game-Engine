package components;

import engine.GameObject;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import engine.EditorHooks;
import engine.TypewriterEffect;

public class UILabelComponent implements ScriptObject, ScreenSpaceRenderer {

    /** Sit on the screen (laid out in game pixels) instead of in the world. */
    public boolean screenSpace = false;

    private transient GameObject owner;

    @Override
    public boolean runsWhilePaused() { return true; }

    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (!screenSpace) return;
        if (owner == null) owner = ScreenUI.findOwner(scene, this);
        if (owner == null) return;
        Graphics2D g = ScreenUI.open(g2, viewX, viewY, viewW, viewH);
        try {
            draw(g, owner);
        } finally {
            g.dispose();
        }
    }

    
    // =========================================================================
    // Editor Fields (These get serialized to JSON scene)
    // =========================================================================
    public String targetText = "Hello Engine!"; // The text you write in your editor
    public int fontSize = 16;
    public int offsetX = 0;
    public int offsetY = 0;
    public String fontName = "Monospaced";
    public String hexColor = "#FFFF00"; // Default: Yellow
    
    // =========================================================================
    // Runtime Fields (Marked 'transient' so Gson NEVER saves them to JSON)
    // =========================================================================
    public transient String text = ""; 
    private transient boolean effectStarted = false;
    
    @Override
    public void Update(GameObject parent) {
        owner = parent;
        if (!effectStarted) {
            effectStarted = true;
            // Start typewriter effect in editor Game Preview tab only.
            // Guard with EditorHooks so a standalone JVM never initializes
            // main.Main (which deadlocks against Swing's AWTTreeLock on the
            // first render of a networked client window).
            if (EditorHooks.isGamePreviewVisible()) {
                TypewriterEffect.start(targetText, shown -> text = shown);
            } else {
                text = targetText;
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (ScreenUI.drawsInWorld(screenSpace)) draw(g2, parent);
    }

    private void draw(Graphics2D g2, GameObject parent) {
        // Reset lifecycle in Editor view. Standalone never touches main.Main.
        if (EditorHooks.isSceneEditorVisible()) {
            effectStarted = false;
            text = targetText; 
        }
        
        // Ensure text is initialized even in standalone mode
        if (text == null || text.isEmpty()) {
            text = targetText;
        }
        
        // Convert the hex string to Color
        Color textColor = ColorUtils.parseHexOrFallback(hexColor, Color.WHITE);
        
        g2.setColor(textColor);
        g2.setFont(new Font(fontName, Font.PLAIN, fontSize));
        
        // Render the current animated text frame
        g2.drawString(text, parent.getGameObject_XPos() + offsetX, parent.getGameObject_YPos() + offsetY);
    }
    
    
}