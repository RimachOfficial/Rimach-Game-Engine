package engine;

import java.awt.event.*;
import java.util.HashSet;
import java.util.Set;

/**
 * Manages keyboard and mouse input for the game loop.
 * <p>
 * Implements Swing's {@link java.awt.event.KeyListener}, {@link java.awt.event.MouseListener},
 * and {@link java.awt.event.MouseMotionListener} to track pressed keys, mouse buttons,
 * and cursor position. Designed to be attached to a Swing component (e.g. {@code GamePanel})
 * and polled each frame from scripts via the thread-local {@link #getCurrent()} accessor.
 * </p>
 *
 * <p>Usage in a script:
 * <pre>{@code
 * InputManager input = InputManager.getCurrent();
 * if (input != null && input.isKeyDown(KeyEvent.VK_SPACE)) {
 *     // jump!
 * }
 * }</pre>
 * </p>
 */
public class InputManager implements KeyListener, MouseListener, MouseMotionListener {
    
    // Track active keys and buttons
    private final Set<Integer> pressedKeys = new HashSet<>();
    private final Set<Integer> pressedMouseButtons = new HashSet<>();
    
    // Track mouse position
    private int mouseX = 0;
    private int mouseY = 0;

    /**
     * The currently active InputManager instance.
     * Set by the owning panel before processing input-dependent logic.
     */
    private static volatile InputManager current;

    public static InputManager getCurrent() {
        return current;
    }

    public static void setCurrent(InputManager manager) {
        current = manager;
    }

    public InputManager() {}

    // --- Public Getters for Game Objects ---
    
    public boolean isKeyDown(int keyCode) {
        return pressedKeys.contains(keyCode);
    }

    public boolean isMouseDown(int buttonCode) {
        return pressedMouseButtons.contains(buttonCode);
    }

    public int getMouseX() { return mouseX; }
    public int getMouseY() { return mouseY; }

    // ==========================================
    // BITMASK HELPERS (for network serialization)
    // ==========================================

    /**
     * Returns a bitmask of all currently pressed key codes.
     * Each bit position corresponds to a key code modulo 32.
     * Note: this is a lossy compression — keys with the same
     * code modulo 32 will collide. Sufficient for WASD/arrows.
     */
    public int getKeyMask() {
        int mask = 0;
        for (int code : pressedKeys) {
            mask |= (1 << (code & 0x1F));
        }
        return mask;
    }

    /**
     * Returns a bitmask of all currently pressed mouse buttons.
     */
    public int getMouseMask() {
        int mask = 0;
        for (int btn : pressedMouseButtons) {
            mask |= (1 << btn);
        }
        return mask;
    }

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