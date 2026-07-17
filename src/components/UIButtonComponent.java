package components;

import engine.ScriptObject;
import engine.GameObject;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

public class UIButtonComponent implements ScriptObject {
    
    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public String text = "Click Me";
    public int width = 120;
    public int height = 40;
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
        // TODO: Hook this up once an Input Manager is implemented.
        // Example integration logic:
        //
        // int mouseX = Input.getMouseX();
        // int mouseY = Input.getMouseY();
        // int px = parent.getGameObject_XPos();
        // int py = parent.getGameObject_YPos();
        //
        // isHovered = (mouseX >= px && mouseX <= px + width && mouseY >= py && mouseY <= py + height);
        // if (isHovered && Input.isMousePressed()) {
        //     isPressed = true;
        //     // Execute click event here
        // } else {
        //     isPressed = false;
        // }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();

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