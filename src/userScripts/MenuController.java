package userScripts;

import components.UIButtonComponent;
import components.UILabelComponent;
import engine.EasingFunctions;
import engine.EditorHooks;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.PlayStartListener;
import engine.PlayStopListener;
import engine.Scene;
import engine.SceneLoader;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Color;
import java.awt.Font;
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
 * DEMO 4: Animated title text using EasingFunctions (the title drops in with a bounce)
 * DEMO 5: R restarts the level by loading its scene file again (SceneLoader)
 *
 * The menu and its buttons keep running while the game is paused. Buttons tell
 * the menu about clicks through click listeners, in the frame of the click.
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
public class MenuController implements ScriptObject, ScreenSpaceRenderer, PlayStartListener, PlayStopListener {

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

    /** Overlay opacity, 0-255. */
    public int overlayAlpha = 170;

    /** Open as the main menu when play starts, with the game paused behind it. */
    public boolean openOnStart = false;

    /** Draw the "=== MAIN MENU ===" / "=== PAUSED ===" caption. */
    public boolean showDebug = true;

    /** How far the title drops in from, in pixels. */
    public int titleDrop = 60;

    /** R starts the level over, loading its scene file again. */
    public boolean restartWithR = true;

    // ==========================================
    // RUNTIME STATE
    // ==========================================

    private transient boolean menuOpen = false;
    public transient boolean gameStarted = false;
    private transient float titleAnimTimer = 0f;
    private transient boolean wired = false;
    private transient boolean openedOnStart = false;
    private transient GameObject self;
    private transient int titleBaseOffsetY;
    private transient boolean titleBaseKnown = false;

    /** Set when R reloads the level, so the reloaded level skips its main menu. */
    private static boolean restarting = false;

    /** @return {@code true} while the menu is showing */
    public boolean isMenuOpen() {
        return menuOpen;
    }

    @Override
    public boolean runsWhilePaused() {
        return true;
    }

    @Override
    public void onPlayStarted(Scene scene) {
        GameObject owner = findOwner(scene);
        if (owner == null) return;
        self = owner;
        wire(owner);
        if (restarting) {
            // Started over with R: straight back into the game
            restarting = false;
            openedOnStart = true;
            gameStarted = true;
            if (startButton != null) startButton.text = "Resume";
            setMenuElementsActive(owner, false);
            return;
        }
        if (openOnStart && !openedOnStart) {
            openedOnStart = true;
            openMenu(owner);
        } else if (!menuOpen) {
            setMenuElementsActive(owner, false);
        }
    }

    @Override
    public void onPlayStopped() {
        if (menuOpen) EngineContext.setGamePaused(false);
    }

    @Override
    public void EarlyUpdate(GameObject parent) {
        self = parent;
        wire(parent);
        if (openOnStart && !openedOnStart) {
            openedOnStart = true;
            openMenu(parent);
            return;
        }
        InputManager input = InputManager.getCurrent();
        if (restartWithR && gameStarted && input != null && input.wasKeyPressed(KeyEvent.VK_R)) {
            log("MenuController: Restarting the level.");
            if (SceneLoader.requestReload()) restarting = true;
            return;
        }
        if (input != null && input.wasKeyPressed(KeyEvent.VK_ESCAPE)) {
            if (!menuOpen) {
                openMenu(parent);
            } else {
                closeMenu(parent);
            }
        }
    }

    @Override
    public void Update(GameObject parent) {
        if (!menuOpen || titleLabel == null) return;
        // DEMO 4: the title drops in with a bounce
        titleAnimTimer += 1f / 60f;
        float t = Math.min(1f, titleAnimTimer / 0.9f);
        if (!titleBaseKnown) {
            titleBaseOffsetY = titleLabel.offsetY;
            titleBaseKnown = true;
        }
        titleLabel.offsetY = titleBaseOffsetY - Math.round(titleDrop * (1f - EasingFunctions.easeOutBounce(t)));
    }

    /** Listens to the buttons once. */
    private void wire(GameObject parent) {
        if (wired) return;
        wired = true;
        if (startButton != null) {
            startButton.addClickListener(() -> {
                if (!menuOpen) return;
                if (!gameStarted) startGame(self); else resumeGame(self);
            });
        }
        if (quitButton != null) {
            quitButton.addClickListener(() -> {
                if (menuOpen) quitGame(self);
            });
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // The overlay is drawn on the screen (renderScreenSpace), above the world and its lighting
    }

    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (!menuOpen) return;
        Color overlayColor;
        try {
            overlayColor = Color.decode(overlayHexColor);
        } catch (NumberFormatException e) {
            overlayColor = Color.BLACK;
        }
        int a = Math.max(0, Math.min(255, overlayAlpha));
        g2.setColor(new Color(overlayColor.getRed(), overlayColor.getGreen(), overlayColor.getBlue(), a));
        g2.fillRect(viewX, viewY, viewW, viewH);
        if (showDebug) {
            g2.setColor(Color.WHITE);
            g2.setFont(new Font("Monospaced", Font.BOLD, Math.max(12, viewH / 30)));
            g2.drawString(gameStarted ? "=== PAUSED ===" : "=== MAIN MENU ===", viewX + 20, viewY + 30);
        }
    }

    // ==========================================
    // MENU ACTIONS
    // ==========================================

    private void openMenu(GameObject parent) {
        menuOpen = true;
        titleAnimTimer = 0f;
        EngineContext.setGamePaused(true);   // DEMO 3: the game stands still behind the menu
        log("MenuController: Menu opened. Press Escape to close.");
        setMenuElementsActive(parent, true);
    }

    private void closeMenu(GameObject parent) {
        if (!gameStarted) {
            log("MenuController: Press 'Start Game' to begin!");
            return;
        }
        menuOpen = false;
        EngineContext.setGamePaused(false);
        log("MenuController: Menu closed. Resuming game.");
        setMenuElementsActive(parent, false);
    }

    private void startGame(GameObject parent) {
        gameStarted = true;
        menuOpen = false;
        EngineContext.setGamePaused(false);
        log("MenuController: Game started!");
        if (startButton != null) {
            startButton.text = "Resume";
        }
        setMenuElementsActive(parent, false);
        TimerManager.delay(0.5f, () -> log("MenuController: Welcome to the game! Press ESC for pause menu."));
    }

    private void resumeGame(GameObject parent) {
        menuOpen = false;
        EngineContext.setGamePaused(false);
        log("MenuController: Game resumed.");
        setMenuElementsActive(parent, false);
    }

    /**
     * Quit: closes the game when it runs on its own; in the editor, starts the
     * scene over at its main menu.
     */
    private void quitGame(GameObject parent) {
        log("MenuController: Quit requested.");
        if (!EditorHooks.isEditorActive()) {
            System.exit(0);
            return;
        }
        if (!SceneLoader.requestReload()) {
            menuOpen = false;
            gameStarted = false;
            EngineContext.setGamePaused(false);
            if (startButton != null) startButton.text = "Start Game";
            setMenuElementsActive(parent, false);
        }
    }

    /**
     * Toggles visibility of all menu UI elements.
     */
    private void setMenuElementsActive(GameObject parent, boolean visible) {
        if (parent == null) return;
        java.util.ArrayList<GameObject> children = parent.getChildren();
        for (GameObject child : children) {
            child.setActive(visible);
            for (GameObject grandchild : child.getChildren()) {
                grandchild.setActive(visible);
            }
        }
    }

    private GameObject findOwner(Scene scene) {
        if (scene == null) return null;
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.getGameObjectScripts().contains(this)) return o;
        }
        return null;
    }

    private static void log(String msg) {
        try {
            ConsolePanel.writeLine(msg);
        } catch (Exception ignored) {
            // headless
        }
    }

    @Override
    public int getExecutionOrder() { return 10; }  // Run late so buttons have updated by now

    @Override
    public int getRenderOrder() { return 100; }    // Render on top of everything
}
