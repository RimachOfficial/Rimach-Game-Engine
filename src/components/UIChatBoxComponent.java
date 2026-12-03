package components;

import engine.GameObject;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import engine.EditorHooks;
import engine.TypewriterEffect;

public class UIChatBoxComponent implements ScriptObject, ScreenSpaceRenderer {

    /** Sit on the screen (laid out in game pixels) instead of in the world. */
    public boolean screenSpace = false;

    private transient GameObject owner;

    @Override
    public boolean runsWhilePaused() { return true; }

    private transient javax.swing.Timer typing;

    /**
     * Shows new text, typed out a character at a time.
     *
     * @param text what the box says now
     */
    public void say(String text) {
        fullText = text != null ? text : "";
        effectStarted = true;
        if (typing != null) typing.stop();
        typing = TypewriterEffect.start(fullText, shown -> currentText = shown);
    }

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
        owner = parent;
        if (!effectStarted) {
            effectStarted = true;
            // Only run the typewriter effect in the editor's Game Preview tab.
            // Guard with EditorHooks so a standalone JVM never initializes
            // main.Main (which deadlocks against Swing's AWTTreeLock on the
            // first render of a networked client window).
            if (EditorHooks.isSceneEditorVisible()) {
                currentText = fullText;
            } else {
                say(fullText);   // type it out while playing, in the editor and standalone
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
            currentText = fullText;
        }
        if (currentText == null) currentText = "";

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