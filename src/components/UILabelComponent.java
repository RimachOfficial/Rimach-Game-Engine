package components;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import main.Main;
import main.TextDisplay;

public class UILabelComponent implements ScriptObject {
    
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
        if (!effectStarted) {
            effectStarted = true;
            // Start typewriter effect in editor Game Preview tab only
            if (Main.getViewportTabs() != null && Main.getViewportTabs().getSelectedIndex() == 1) {
                new TextDisplay(targetText, this);
            } else {
                text = targetText;
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Reset lifecycle in Editor view
        if (Main.getViewportTabs() != null && Main.getViewportTabs().getSelectedIndex() == 0) {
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