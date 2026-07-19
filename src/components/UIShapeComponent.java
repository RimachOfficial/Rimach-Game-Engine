package components;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

public class UIShapeComponent implements ScriptObject {

    public int width = 50;
    public int height = 50;
    public int offsetX = 0;
    public int offsetY = 0;
    public String hexColor = "#FF0000"; // Default Red
    public boolean isOval = false; // Checkbox toggle in inspector: false = Rect, true = Oval

    @Override
    public void Update(GameObject parent) {
        // Static shape, no update logic needed
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;

        try {
            g2.setColor(Color.decode(hexColor));
        } catch (NumberFormatException e) {
            g2.setColor(Color.RED);
        }

        if (isOval) {
            g2.fillOval(x, y, width, height);
        } else {
            g2.fillRect(x, y, width, height);
        }
    }
}