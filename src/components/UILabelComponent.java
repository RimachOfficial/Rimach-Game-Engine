package components;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Font;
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
        if (Main.getViewportTabs() != null && Main.getViewportTabs().getSelectedIndex() == 1) {
            if (!effectStarted) {
                effectStarted = true;
                // Kick off the overloaded TextDisplay!
                new TextDisplay(targetText, this);
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        
        // --- AUTO-RESET LIFECYCLE ---
       
        if (Main.getViewportTabs() != null && Main.getViewportTabs().getSelectedIndex() == 0) {
            effectStarted = false;
            text = targetText; 
        }
        
        // Convert the hex string to Color
        Color textColor;
        try {
            textColor = Color.decode(hexColor);
        } catch (NumberFormatException e) {
            textColor = Color.WHITE;
        }
        
        g2.setColor(textColor);
        g2.setFont(new Font(fontName, Font.PLAIN, fontSize));
        
        // Render the current animated text frame
        g2.drawString(text, parent.getGameObject_XPos() + offsetX, parent.getGameObject_YPos() + offsetY);
    }
    
    
}