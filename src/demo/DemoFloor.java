package demo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Draws the cave floor as stone tiles with a few cracks and pebbles. Only the
 * tiles in view are drawn, so a large floor costs little.
 */
public class DemoFloor implements ScriptObject {

    public int width = 2000;
    public int height = 1280;
    public int tile = 64;
    public String colorA = "#2B2A35";
    public String colorB = "#302E3B";

    @Override
    public void Update(GameObject parent) {
        // Static scenery.
    }

    @Override
    public int getRenderOrder() { return -100; }

    @Override
    public void Render(Graphics2D g, GameObject parent) {
        int ox = parent.getGameObject_XPos(), oy = parent.getGameObject_YPos();
        Rectangle view = new Rectangle(ox, oy, width, height);
        Rectangle visible = DemoArt.visibleArea(g);
        if (visible != null) view = view.intersection(visible);
        if (view.isEmpty()) return;
        Color a = DemoArt.color(colorA, new Color(0x2B2A35));
        Color b = DemoArt.color(colorB, new Color(0x302E3B));
        Color crack = new Color(0, 0, 0, 60);
        Color pebble = new Color(255, 255, 255, 18);

        int c0 = Math.max(0, (view.x - ox) / tile), c1 = Math.min((width - 1) / tile, (view.x + view.width - ox) / tile);
        int r0 = Math.max(0, (view.y - oy) / tile), r1 = Math.min((height - 1) / tile, (view.y + view.height - oy) / tile);
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                int x = ox + c * tile, y = oy + r * tile;
                int h = hash(c, r);
                g.setColor(((c + r) & 1) == 0 ? a : b);
                g.fillRect(x, y, Math.min(tile, ox + width - x), Math.min(tile, oy + height - y));
                g.setColor(crack);
                g.drawLine(x, y, x + tile - 1, y);
                g.drawLine(x, y, x, y + tile - 1);
                if ((h & 7) == 0) {
                    int sx = x + 10 + (h >>> 4) % (tile - 20), sy = y + 10 + (h >>> 10) % (tile - 20);
                    g.drawLine(sx, sy, sx + 9, sy + 5);
                    g.drawLine(sx + 9, sy + 5, sx + 14, sy + 2);
                }
                if ((h & 3) == 1) {
                    g.setColor(pebble);
                    g.fillOval(x + (h >>> 6) % (tile - 8), y + (h >>> 14) % (tile - 8), 4, 3);
                }
            }
        }
    }

    private static int hash(int x, int y) {
        int h = x * 73856093 ^ y * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ (h >>> 15)) & 0x7fffffff;
    }
}
