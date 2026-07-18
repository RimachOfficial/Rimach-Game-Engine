package engine;

import java.awt.event.*;
import java.util.HashSet;
import java.util.Set;

public class InputManager implements KeyListener, MouseListener, MouseMotionListener {
    
    // Singleton instance
    private static InputManager instance;

    // Track active keys and buttons
    private final Set<Integer> pressedKeys = new HashSet<>();
    private final Set<Integer> pressedMouseButtons = new HashSet<>();
    
    // Track mouse position
    private int mouseX = 0;
    private int mouseY = 0;

    // Private constructor for Singleton
    private InputManager() {}

    public static InputManager getInstance() {
        if (instance == null) {
            instance = new InputManager();
        }
        return instance;
    }

    // --- Public Getters for Game Objects ---
    
    public boolean isKeyDown(int keyCode) {
        return pressedKeys.contains(keyCode);
    }

    public boolean isMouseDown(int buttonCode) {
        return pressedMouseButtons.contains(buttonCode);
    }

    public int getMouseX() { return mouseX; }
    public int getMouseY() { return mouseY; }

    // --- Swing Listener Implementations ---

    @Override
    public void keyPressed(KeyEvent e) { pressedKeys.add(e.getKeyCode()); }

    @Override
    public void keyReleased(KeyEvent e) { pressedKeys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) { /* Not needed for raw input */ }

    @Override
    public void mousePressed(MouseEvent e) { pressedMouseButtons.add(e.getButton()); }

    @Override
    public void mouseReleased(MouseEvent e) { pressedMouseButtons.remove(e.getButton()); }

    @Override
    public void mouseMoved(MouseEvent e) { mouseX = e.getX(); mouseY = e.getY(); }

    @Override
    public void mouseDragged(MouseEvent e) { mouseX = e.getX(); mouseY = e.getY(); }

    @Override public void mouseClicked(MouseEvent e) {}
    @Override public void mouseEntered(MouseEvent e) {}
    @Override public void mouseExited(MouseEvent e) {}
}