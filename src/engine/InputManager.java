package engine;

import java.awt.event.*;
import java.util.Collections;
import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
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
    
    // Keys and buttons held right now. Swing's thread writes them, the game loop reads them.
    private final Set<Integer> pressedKeys = ConcurrentHashMap.newKeySet();
    private final Set<Integer> pressedMouseButtons = ConcurrentHashMap.newKeySet();

    // Presses since the last frame began, and the presses the current frame reports.
    // A press is kept until a frame has seen it, however soon the key is let go.
    private final Object frameLock = new Object();
    private Set<Integer> keysPressedSinceFrame = new HashSet<>();
    private Set<Integer> buttonsPressedSinceFrame = new HashSet<>();
    private volatile Set<Integer> keysPressedThisFrame = Collections.emptySet();
    private volatile Set<Integer> buttonsPressedThisFrame = Collections.emptySet();
    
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
    
    /**
     * @return {@code true} while the key is held, and for the frame after a
     *         press even if it was let go before that frame (a quick tap)
     */
    public boolean isKeyDown(int keyCode) {
        return pressedKeys.contains(keyCode) || keysPressedThisFrame.contains(keyCode);
    }

    /**
     * @return {@code true} in the one frame after the key went down. Holding
     *         the key (with keyboard auto-repeat) is a single press.
     */
    public boolean wasKeyPressed(int keyCode) {
        return keysPressedThisFrame.contains(keyCode);
    }

    /** @return {@code true} while the button is held, and for the frame after a quick click */
    public boolean isMouseDown(int buttonCode) {
        return pressedMouseButtons.contains(buttonCode) || buttonsPressedThisFrame.contains(buttonCode);
    }

    /** @return {@code true} in the one frame after the mouse button went down */
    public boolean wasMousePressed(int buttonCode) {
        return buttonsPressedThisFrame.contains(buttonCode);
    }

    /**
     * Starts a frame of input: the presses that arrived since the last frame
     * become this frame's presses. The game loop calls it once at the start
     * of every tick.
     */
    public void beginFrame() {
        synchronized (frameLock) {
            keysPressedThisFrame = keysPressedSinceFrame.isEmpty()
                ? Collections.emptySet() : keysPressedSinceFrame;
            buttonsPressedThisFrame = buttonsPressedSinceFrame.isEmpty()
                ? Collections.emptySet() : buttonsPressedSinceFrame;
            if (!keysPressedSinceFrame.isEmpty()) keysPressedSinceFrame = new HashSet<>();
            if (!buttonsPressedSinceFrame.isEmpty()) buttonsPressedSinceFrame = new HashSet<>();
        }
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
    public void keyPressed(KeyEvent e) {
        // Auto-repeat sends more presses while held; only the first one is a press
        if (pressedKeys.add(e.getKeyCode())) {
            synchronized (frameLock) {
                keysPressedSinceFrame.add(e.getKeyCode());
            }
        }
    }

    @Override
    public void keyReleased(KeyEvent e) { pressedKeys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) { /* Not needed for raw input */ }

    @Override
    public void mousePressed(MouseEvent e) {
        if (pressedMouseButtons.add(e.getButton())) {
            synchronized (frameLock) {
                buttonsPressedSinceFrame.add(e.getButton());
            }
        }
    }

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