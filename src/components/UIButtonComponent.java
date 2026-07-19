package components;

import engine.GameObject;
import engine.InputManager;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;

public class UIButtonComponent implements ScriptObject {
    
    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public String text = "Click Me";
    public int width = 120;
    public int height = 40;
    public int offsetX = 0;
    public int offsetY = 0;
    public String bgHexColor = "#444444";
    public String textHexColor = "#FFFFFF";
    public int fontSize = 14;
    
    // ==========================================
    // INTERNAL STATE
    // ==========================================
    // Transient prevents Gson from saving these to the scene file 
    // and hides them from the dynamic inspector.
    public transient boolean isHovered = false;
    public transient boolean isPressed = false;

    @Override
    public void Update(GameObject parent) {
        InputManager input = InputManager.getInstance();
        
        int mouseX = input.getMouseX();
        int mouseY = input.getMouseY();
        int px = parent.getGameObject_XPos() + offsetX;
        int py = parent.getGameObject_YPos() + offsetY;
        
        // 1. Check if Mouse is Hovering
        isHovered = (mouseX >= px && mouseX <= px + width && mouseY >= py && mouseY <= py + height);
        
        // 2. Check Click State (MouseEvent.BUTTON1 is Left-Click)
        if (isHovered && input.isMouseDown(MouseEvent.BUTTON1)) {
            if (!isPressed) {
                isPressed = true;
                onClick(); 
            }
        } else {
            isPressed = false;
        }
    }

    private void onClick() {
        System.out.println("Button Clicked: " + text);
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;

        // Safely parse the hex colors, defaulting to gray/white if malformed
        Color bgColor;
        Color fgColor;
        try {
            bgColor = Color.decode(bgHexColor);
            fgColor = Color.decode(textHexColor);
        } catch (NumberFormatException e) {
            bgColor = Color.GRAY;
            fgColor = Color.WHITE;
        }

        // Draw background with visual state changes for interaction feedback
        if (isPressed) {
            g2.setColor(bgColor.darker());
        } else if (isHovered) {
            g2.setColor(bgColor.brighter());
        } else {
            g2.setColor(bgColor);
        }
        g2.fillRect(x, y, width, height);
        
        // Draw standard border
        g2.setColor(Color.BLACK);
        g2.drawRect(x, y, width, height);

        // Draw centered text
        g2.setColor(fgColor);
        g2.setFont(new Font("Arial", Font.BOLD, fontSize));
        FontMetrics metrics = g2.getFontMetrics();
        
        int textX = x + (width - metrics.stringWidth(text)) / 2;
        int textY = y + ((height - metrics.getHeight()) / 2) + metrics.getAscent();
        
        g2.drawString(text, textX, textY);
    }
}