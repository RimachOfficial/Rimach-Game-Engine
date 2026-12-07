package components;

import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.math.ColorUtils;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;

public class UIButtonComponent implements ScriptObject, ScreenSpaceRenderer {
    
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

    /** Sit on the screen (laid out in game pixels) instead of in the world. */
    public boolean screenSpace = false;

    /** A hidden button is not drawn and can't be clicked. */
    public boolean visible = true;

    private transient boolean clicked = false;
    private transient GameObject owner;

    /** @return {@code true} in the frame the button was clicked (once per click) */
    public boolean wasClicked() { return clicked; }

    @Override
    public boolean runsWhilePaused() { return true; }

    @Override
    public void Update(GameObject parent) {
        owner = parent;
        InputManager input = InputManager.getCurrent();
        clicked = false;
        if (!visible) {
            isHovered = false;
            isPressed = false;
            return;
        }
        if (input == null) return;

        int mouseX = ScreenUI.mouseX(input, screenSpace);
        int mouseY = ScreenUI.mouseY(input, screenSpace);
        int px = parent.getGameObject_XPos() + offsetX;
        int py = parent.getGameObject_YPos() + offsetY;
        
        // 1. Check if Mouse is Hovering
        isHovered = (mouseX >= px && mouseX <= px + width && mouseY >= py && mouseY <= py + height);
        
        // 2. Check Click State (MouseEvent.BUTTON1 is Left-Click)
        // A click is a press that happened over the button, however quick
        if (isHovered && input.wasMousePressed(MouseEvent.BUTTON1)) {
            clicked = true;
            onClick();
        }
        isPressed = isHovered && input.isMouseDown(MouseEvent.BUTTON1);
    }

    private transient java.util.List<Runnable> clickListeners;

    /**
     * Calls {@code listener} whenever the button is clicked, in the frame of the click.
     *
     * @param listener what to do on a click
     */
    public void addClickListener(Runnable listener) {
        if (listener == null) return;
        if (clickListeners == null) clickListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        clickListeners.add(listener);
    }

    /** Removes a listener added with {@link #addClickListener}. */
    public void removeClickListener(Runnable listener) {
        if (clickListeners != null) clickListeners.remove(listener);
    }

    /** Clicks the button from code, as if the player did; a hidden button ignores it. */
    public void click() {
        if (!visible) return;
        clicked = true;
        onClick();
    }

    private void onClick() {
        if (clickListeners != null) {
            for (Runnable r : clickListeners) r.run();
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (ScreenUI.drawsInWorld(screenSpace)) draw(g2, parent);
    }

    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (!screenSpace) return;
        GameObject parent = owner(scene);
        if (parent == null) return;
        Graphics2D g = ScreenUI.open(g2, viewX, viewY, viewW, viewH);
        try {
            draw(g, parent);
        } finally {
            g.dispose();
        }
    }

    private GameObject owner(Scene scene) {
        if (owner == null) owner = ScreenUI.findOwner(scene, this);
        return owner;
    }

    private void draw(Graphics2D g2, GameObject parent) {
        if (!visible) return;
        int x = parent.getGameObject_XPos() + offsetX;
        int y = parent.getGameObject_YPos() + offsetY;

        // Safely parse the hex colors, defaulting to gray/white if malformed
        Color bgColor = ColorUtils.parseHexOrFallback(bgHexColor, Color.GRAY);
        Color fgColor = ColorUtils.parseHexOrFallback(textHexColor, Color.WHITE);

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