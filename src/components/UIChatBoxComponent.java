package components;

import engine.GameObject;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import main.EditorHooks;
import main.Main;
import main.TextDisplay;

public class UIChatBoxComponent implements ScriptObject {
    
    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public String fullText = "Welcome to Rimach Engine! This text will automatically wrap and type out.";
    public int width = 250;
    public int height = 100;
    public int offsetX = 0;
    public int offsetY = 0;
    public int padding = 15;
    public String bgHexColor = "#000080"; // Classic RPG Blue
    public String textHexColor = "#FFFFFF";
    public int fontSize = 14;
    
    // ==========================================
    // INTERNAL STATE
    // ==========================================
    public transient String currentText = "";
    private transient boolean effectStarted = false;

    @Override
    public void Update(GameObject parent) {
        if (!effectStarted) {
            effectStarted = true;
            // Only run the typewriter effect in the editor's Game Preview tab.
            // Guard with EditorHooks so a standalone JVM never initializes
            // main.Main (which deadlocks against Swing's AWTTreeLock on the
            // first render of a networked client window).
            if (EditorHooks.isEditorActive() && Main.getViewportTabs() != null
                    && Main.getViewportTabs().getSelectedIndex() == 1) {
                new TextDisplay(fullText, this);
            } else {
                currentText = fullText; // Show full text immediately in standalone
            }
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Reset lifecycle in Editor view. Standalone never touches main.Main.
        if (EditorHooks.isEditorActive() && Main.getViewportTabs() != null
                && Main.getViewportTabs().getSelectedIndex() == 0) {
            effectStarted = false;
            currentText = fullText;
        } else if (!EditorHooks.isEditorActive()) {
            // Standalone mode: ensure text is set
            if (currentText == null || currentText.isEmpty()) {
                currentText = fullText;
            }
        }

        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;

        // Safely parse colors
        Color bgColor = ColorUtils.parseHexOrFallback(bgHexColor, Color.BLUE);
        Color fgColor = ColorUtils.parseHexOrFallback(textHexColor, Color.WHITE);

        // --- Draw the Chat Box ---
        g2.setColor(bgColor);
        g2.fillRoundRect(x, y, width, height, 15, 15);
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(3));
        g2.drawRoundRect(x, y, width, height, 15, 15);

        // --- Draw the Word-Wrapped Text ---
        g2.setColor(fgColor);
        g2.setFont(new Font("Monospaced", Font.BOLD, fontSize));
        FontMetrics fm = g2.getFontMetrics();

        int cursorX = x + padding;
        int cursorY = y + padding + fm.getAscent();
        int maxWidth = width - (padding * 2);

        // Split text by spaces and wrap lines dynamically
        String[] words = currentText.split(" ");
        String currentLine = "";

        for (String word : words) {
            if (fm.stringWidth(currentLine + word) < maxWidth) {
                currentLine += word + " ";
            } else {
                g2.drawString(currentLine, cursorX, cursorY);
                currentLine = word + " ";
                cursorY += fm.getHeight(); // Move down one line
            }
        }
        
        // Draw any remaining text
        if (!currentLine.isEmpty()) {
            g2.drawString(currentLine, cursorX, cursorY);
        }
    }
}