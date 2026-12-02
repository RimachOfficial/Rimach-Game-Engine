package demo;

import java.awt.Color;
import java.awt.Graphics2D;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Draws a block of cave rock. Collision comes from a solid
 * {@link components.UIColliderComponent} of the same size on the object.
 */
public class DemoWall implements ScriptObject {

    public int width = 64;
    public int height = 64;
    public String color = "#3B3548";

    @Override
    public void Update(GameObject parent) {
        // Static scenery.
    }

    @Override
    public void Render(Graphics2D g, GameObject parent) {
        int x = parent.getGameObject_XPos(), y = parent.getGameObject_YPos();
        java.awt.Rectangle view = DemoArt.visibleArea(g);
        if (view != null && !view.intersects(x - 8, y - 8, width + 16, height + 24)) return;
        Color base = DemoArt.color(color, new Color(0x3B3548));
        // Drop shadow on the floor
        g.setColor(new Color(0, 0, 0, 70));
        g.fillRect(x + 4, y + height, width, 8);
        // Body and a lighter top face
        g.setColor(base.darker());
        g.fillRect(x, y, width, height);
        int top = Math.min(12, height / 3);
        g.setColor(base);
        g.fillRect(x, y, width, height - top);
        g.setColor(base.brighter());
        g.fillRect(x, y, width, 3);
        // Bricks
        g.setColor(new Color(0, 0, 0, 45));
        int row = 0;
        for (int by = y + 16; by < y + height - top; by += 16, row++) {
            g.drawLine(x, by, x + width - 1, by);
            for (int bx = x + ((row % 2) == 0 ? 24 : 8); bx < x + width; bx += 32) {
                g.drawLine(bx, by - 16, bx, by);
            }
        }
        g.setColor(new Color(0, 0, 0, 90));
        g.drawRect(x, y, width - 1, height - 1);
    }
}
