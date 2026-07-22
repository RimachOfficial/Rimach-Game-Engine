package userScripts;

import components.UIButtonComponent;
import components.UILabelComponent;
import engine.GameObject;
import engine.InputManager;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import main.ConsolePanel;

/**
 * Menu Controller — UI Menu Demo
 * 
 * Demonstrates:
 *   - Create a main menu or pause menu overlay using UI components
 *   - Button click handling with state management
 *   - Game state toggling (menu open/closed, game paused)
 *   - UI layout with labels, shapes, and buttons
 * 
 * DEMO 1: Toggle menu visibility with Escape key
 * DEMO 2: Button click callbacks (Start, Resume, Quit)
 * DEMO 3: Game pause while menu is open
 * DEMO 4: Animated title text using EasingFunctions concept
 * 
 * Setup Instructions:
 *   1. Create a GameObject named "MenuController"
 *   2. Attach this script to it
 *   3. Create child GameObjects for menu elements:
 *      - "Title Label" with UILabelComponent (text = "My Game")
 *      - "Start Button" with UIButtonComponent (text = "Start Game")
 *      - "Quit Button" with UIButtonComponent (text = "Quit")
 *   4. Reference them in the inspector fields below
 */
public class MenuController implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    
    /** Reference to the title label child object. */
    public UILabelComponent titleLabel;
    
    /** Reference to the start/resume button component. */
    public UIButtonComponent startButton;
    
    /** Reference to the quit button component. */
    public UIButtonComponent quitButton;
    
    /** Background overlay color when menu is open (semi-transparent). */
    public String overlayHexColor = "#000000";

    // ==========================================
    // RUNTIME STATE
    // ==========================================
    private transient boolean menuOpen = false;
    private transient boolean gameStarted = false;
    private transient float titleAnimTimer = 0f;

    @Override
    public void EarlyUpdate(GameObject parent) {
        // ---------------------------------------------------------------
        // DEMO 1: Toggle menu with Escape key
        // ---------------------------------------------------------------
        InputManager input = InputManager.getCurrent();
        if (input.isKeyDown(KeyEvent.VK_ESCAPE)) {
            if (!menuOpen) {
                openMenu(parent);
            } else {
                closeMenu(parent);
            }
        }

        // ---------------------------------------------------------------
        // DEMO 3: If menu is open, prevent game updates (simulate pause)
        // ---------------------------------------------------------------
        // Actual pausing would require the engine's game loop to check
        // this state. For now, we just log the pause state.
        if (menuOpen && gameStarted) {
            // Game is "paused" — other scripts still run, but the menu
            // overlay is drawn and input is handled by buttons.
            // A real implementation would set a global pause flag.
        }
    }

    @Override
    public void Update(GameObject parent) {
        if (!menuOpen) return;

        // ---------------------------------------------------------------
        // DEMO 2: Check button clicks
        // ---------------------------------------------------------------
        
        // Start / Resume button
        if (startButton != null && startButton.isPressed) {
            if (!gameStarted) {
                // First time: start the game
                startGame(parent);
            } else {
                // Resume from pause
                resumeGame(parent);
            }
        }

        // Quit button
        if (quitButton != null && quitButton.isPressed) {
            quitGame(parent);
        }

        // ---------------------------------------------------------------
        // DEMO 4: Animate title position (simple bounce)
        // ---------------------------------------------------------------
        if (titleLabel != null) {
            titleAnimTimer += 1f / 60f;
            float bounceY = (float) Math.sin(titleAnimTimer * 2.0f) * 3.0f;
            titleLabel.offsetY = (int) bounceY;
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!menuOpen) return;

        // Draw full-screen semi-transparent overlay
        Color overlayColor;
        try {
            overlayColor = Color.decode(overlayHexColor);
        } catch (NumberFormatException e) {
            overlayColor = Color.BLACK;
        }
        g2.setColor(new Color(overlayColor.getRed(), overlayColor.getGreen(), overlayColor.getBlue(), 180));
        g2.fillRect(-5000, -5000, 10000, 10000);

        // Draw menu state indicator
        g2.setColor(Color.WHITE);
        if (!gameStarted) {
            g2.drawString("=== MAIN MENU ===", parent.getGameObject_XPos() + 40, parent.getGameObject_YPos() + 120);
        } else {
            g2.drawString("=== PAUSED ===", parent.getGameObject_XPos() + 40, parent.getGameObject_YPos() + 120);
        }
    }

    // ==========================================
    // MENU ACTIONS
    // ==========================================

    private void openMenu(GameObject parent) {
        menuOpen = true;
        ConsolePanel.writeLine("MenuController: Menu opened. Press Escape to close.");

        // Make menu elements visible (set active)
        setMenuElementsActive(parent, true);
    }

    private void closeMenu(GameObject parent) {
        if (!gameStarted) {
            // Don't close the main menu if the game hasn't started
            ConsolePanel.writeLine("MenuController: Press 'Start Game' to begin!");
            return;
        }
        menuOpen = false;
        ConsolePanel.writeLine("MenuController: Menu closed. Resuming game.");

        // Hide menu elements when closed
        setMenuElementsActive(parent, false);
    }

    private void startGame(GameObject parent) {
        gameStarted = true;
        menuOpen = false;
        ConsolePanel.writeLine("MenuController: Game started!");

        // Update button text
        if (startButton != null) {
            startButton.text = "Resume";
        }

        // Hide menu elements
        setMenuElementsActive(parent, false);

        // Show a delayed welcome
        TimerManager.delay(0.5f, () -> {
            ConsolePanel.writeLine("MenuController: Welcome to the game! Press ESC for pause menu.");
        });
    }

    private void resumeGame(GameObject parent) {
        menuOpen = false;
        ConsolePanel.writeLine("MenuController: Game resumed.");
        setMenuElementsActive(parent, false);
    }

    private void quitGame(GameObject parent) {
        ConsolePanel.writeLine("MenuController: Quit requested.");
        // In a real game, this would save state and exit.
        // For the demo, we just log it and close the menu.
        menuOpen = false;
        gameStarted = false;
        if (startButton != null) {
            startButton.text = "Start Game";
        }
        setMenuElementsActive(parent, false);
    }

    /**
     * Toggles visibility of all menu UI elements.
     */
    private void setMenuElementsActive(GameObject parent, boolean visible) {
        // Find child objects by traversing the hierarchy
        java.util.ArrayList<GameObject> children = parent.getChildren();
        for (GameObject child : children) {
            child.setActive(visible);
            // Also toggle grandchildren
            for (GameObject grandchild : child.getChildren()) {
                grandchild.setActive(visible);
            }
        }
    }

    @Override
    public int getExecutionOrder() { return 10; }  // Run late so buttons have updated by now

    @Override
    public int getRenderOrder() { return 100; }    // Render on top of everything
}