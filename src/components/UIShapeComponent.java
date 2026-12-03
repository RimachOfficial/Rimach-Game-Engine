package components;

import engine.GameObject;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.Color;
import java.awt.Graphics2D;

public class UIShapeComponent implements ScriptObject, ScreenSpaceRenderer {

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


    public int width = 50;
    public int height = 50;
    public int offsetX = 0;
    public int offsetY = 0;
    public String hexColor = "#FF0000"; // Default Red
    public boolean isOval = false; // Checkbox toggle in inspector: false = Rect, true = Oval

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        // Static shape, no update logic needed
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (ScreenUI.drawsInWorld(screenSpace)) draw(g2, parent);
    }

    private void draw(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;

        g2.setColor(ColorUtils.parseHexOrFallback(hexColor, Color.RED));

        if (isOval) {
            g2.fillOval(x, y, width, height);
        } else {
            g2.fillRect(x, y, width, height);
        }
    }
}