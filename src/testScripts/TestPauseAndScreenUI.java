package testScripts;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import components.UIButtonComponent;
import components.UIChatBoxComponent;
import components.UILabelComponent;
import components.UIShapeComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.SceneLoader;
import engine.SceneRenderer;
import engine.ScriptHooks;
import engine.ScriptObject;
import engine.TimerManager;

/**
 * Two things a game's menus need from the engine:
 * <ul>
 *   <li>a pause a script can switch on and off: the game stands still, while
 *       the scripts that run the menu keep running;</li>
 *   <li>UI that sits on the screen rather than in the world: it stays put
 *       when the camera moves, isn't darkened by lighting, and is clicked
 *       where it is drawn.</li>
 * </ul>
 */
public class TestPauseAndScreenUI {

    private static final float DT = 1f / 60f;
    private static final int W = 320, H = 180;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private final javax.swing.JPanel source = new javax.swing.JPanel();

    public void run() {
        results.add("=== TestPauseAndScreenUI ===");
        try {
            testPausedGameSkipsGameScripts();
            testScriptsThatRunWhilePausedKeepRunning();
            testTimersWaitWhilePaused();
            testLoadingASceneOrStoppingUnpauses();
            testUIRunsWhilePaused();
            testScreenSpaceButtonIsClickedWhereItIsDrawn();
            testAQuickClickIsOneClick();
            testWorldButtonFollowsTheCamera();
            testScreenSpaceUIIsDrawnOverTheScreenNotTheWorld();
            testScreenSpaceUIScalesWithTheWindow();
        } finally {
            EngineContext.setGamePaused(false);
            InputManager.setCurrent(null);
            Camera.setCurrent(null);
            SceneLoader.reset();
        }
        results.add("TestPauseAndScreenUI: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() {
        return results;
    }

    private void check(boolean condition, String label) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label);
            failed++;
        }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private static class Counter implements ScriptObject {
        int updates;
        @Override public void Update(GameObject parent) { updates++; }
        @Override public void Render(Graphics2D g2, GameObject parent) {}
    }

    private static final class MenuLike extends Counter {
        @Override public boolean runsWhilePaused() { return true; }
    }

    private final class Game {
        final Scene scene = new Scene();
        final CollisionSystem cs = new CollisionSystem();
        final Camera camera = new Camera(W, H);
        final InputManager input = new InputManager();
        Game() {
            EngineContext.initialize(cs, scene);
            Camera.setCurrent(camera);
            InputManager.setCurrent(input);
        }
        GameObject add(String name, int x, int y, ScriptObject... scripts) {
            GameObject o = new GameObject(x, y, name);
            for (ScriptObject s : scripts) o.Add_Script(s);
            scene.Add_GameObjects(o);
            return o;
        }
        void frames(int n) {
            for (int i = 0; i < n; i++) GameLoopRunner.tick(DT, camera, cs, scene, input);
        }
        void mouseTo(int x, int y) {
            input.mouseMoved(new MouseEvent(source, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false, MouseEvent.NOBUTTON));
        }
        void click(int x, int y) {
            mouseTo(x, y);
            input.mousePressed(new MouseEvent(source, MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
            input.mouseReleased(new MouseEvent(source, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
        }
    }

    // ==========================================
    // PAUSE
    // ==========================================

    private void testPausedGameSkipsGameScripts() {
        Game g = new Game();
        Counter game = new Counter();
        g.add("Thing", 0, 0, game);
        g.frames(2);
        EngineContext.setGamePaused(true);
        g.frames(5);
        check(EngineContext.isGamePaused() && game.updates == 2,
            "While the game is paused, game scripts are not updated (" + game.updates + ")");
        EngineContext.setGamePaused(false);
        g.frames(1);
        check(game.updates == 3, "Unpausing carries on where it stopped");
    }

    private void testScriptsThatRunWhilePausedKeepRunning() {
        Game g = new Game();
        MenuLike menu = new MenuLike();
        g.add("Menu", 0, 0, menu);
        EngineContext.setGamePaused(true);
        g.frames(3);
        check(menu.updates == 3, "A script that runs while paused (a menu) keeps updating");
        EngineContext.setGamePaused(false);
    }

    private void testTimersWaitWhilePaused() {
        Game g = new Game();
        g.add("Thing", 0, 0, new Counter());
        boolean[] fired = new boolean[1];
        TimerManager.delay(0.1f, () -> fired[0] = true);
        EngineContext.setGamePaused(true);
        g.frames(30);
        boolean waited = !fired[0];
        EngineContext.setGamePaused(false);
        g.frames(10);
        check(waited && fired[0], "Game timers wait while paused and run on afterwards");
    }

    private void testLoadingASceneOrStoppingUnpauses() {
        EngineContext.setGamePaused(true);
        GameLoopRunner.stop(null, null);
        check(!EngineContext.isGamePaused(), "Stopping play unpauses the game");

        java.io.File f = new java.io.File(System.getProperty("java.io.tmpdir"), "pause_reload_" + System.nanoTime() + "_scene.json");
        try {
            Scene s = new Scene();
            s.Add_GameObjects(new GameObject(0, 0, "Box"));
            s.saveScene(f.getPath());
            Scene played = Scene.loadScene(f.getPath());
            played.setFilePath(f.getPath());
            CollisionSystem cs = new CollisionSystem();
            EngineContext.initialize(cs, played);
            EngineContext.setGamePaused(true);
            SceneLoader.requestReload();
            Scene next = GameLoopRunner.tick(DT, new Camera(W, H), cs, played, null);
            check(next != played && !EngineContext.isGamePaused(), "A newly loaded scene starts unpaused");
        } finally {
            f.delete();
            EngineContext.setGamePaused(false);
        }
    }

    private void testUIRunsWhilePaused() {
        check(new UIButtonComponent().runsWhilePaused() && new UILabelComponent().runsWhilePaused()
                && new UIShapeComponent().runsWhilePaused() && new UIChatBoxComponent().runsWhilePaused(),
            "UI components keep working while the game is paused");
    }

    // ==========================================
    // SCREEN-SPACE UI
    // ==========================================

    private UIButtonComponent button(boolean screenSpace) {
        UIButtonComponent b = new UIButtonComponent();
        b.screenSpace = screenSpace;
        b.width = 80;
        b.height = 30;
        return b;
    }

    private void testScreenSpaceButtonIsClickedWhereItIsDrawn() {
        Game g = new Game();
        UIButtonComponent b = button(true);
        g.add("Start", 100, 50, b);
        g.add("Hero", 900, 900);
        g.camera.setFollowTarget(g.scene.findGameObject("Hero"));
        g.frames(2); // the camera is far from the origin now
        g.mouseTo(120, 60);
        g.frames(1);
        check(b.isHovered, "A screen-space button is hovered where it sits on the screen, wherever the camera is");
        g.click(120, 60);
        g.frames(1);
        check(b.wasClicked(), "Clicking it reports a click");
        g.frames(1);
        check(!b.wasClicked(), "A click is reported for one frame");
    }

    private void testAQuickClickIsOneClick() {
        Game g = new Game();
        UIButtonComponent b = button(true);
        g.add("Start", 10, 10, b);
        EngineContext.setGamePaused(true);
        g.frames(1);
        g.click(20, 20); // press and release between two frames
        g.frames(1);
        boolean clicked = b.wasClicked();
        g.frames(1);
        check(clicked && !b.wasClicked(), "A quick click between frames is one click, even while paused");
        EngineContext.setGamePaused(false);
    }

    private void testWorldButtonFollowsTheCamera() {
        Game g = new Game();
        UIButtonComponent b = button(false);
        g.add("Sign", 1000, 1000, b);
        GameObject hero = g.add("Hero", 1000, 1000);
        g.camera.setSmoothSpeed(1f); // settle at once, so the next frame doesn't move it
        g.camera.setFollowTarget(hero);
        g.frames(2);
        int sx = g.camera.worldToScreenX(1010), sy = g.camera.worldToScreenY(1010);
        g.mouseTo(sx, sy);
        g.frames(1);
        check(b.isHovered, "A button in the world is hovered where it appears on screen after the camera moved");
    }

    /** Renders one frame of the world and then the screen-space pass, like the game window does. */
    private BufferedImage frame(Scene scene, Camera cam, int viewW, int viewH) {
        BufferedImage img = new BufferedImage(viewW, viewH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            BufferedImage world = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
            Graphics2D wg = world.createGraphics();
            SceneRenderer.renderScene(wg, cam, scene, new ArrayList<>(), true, W, H);
            wg.dispose();
            g.drawImage(world, 0, 0, viewW, viewH, null);
            ScriptHooks.renderScreenSpace(scene, g, 0, 0, viewW, viewH);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static boolean near(int argb, Color c) {
        Color a = new Color(argb, true);
        return Math.abs(a.getRed() - c.getRed()) < 12 && Math.abs(a.getGreen() - c.getGreen()) < 12
            && Math.abs(a.getBlue() - c.getBlue()) < 12;
    }

    private void testScreenSpaceUIIsDrawnOverTheScreenNotTheWorld() {
        Game g = new Game();
        UIShapeComponent panel = new UIShapeComponent();
        panel.screenSpace = true;
        panel.width = 40;
        panel.height = 20;
        panel.hexColor = "#00FF00";
        g.add("Panel", 10, 10, panel);
        GameObject hero = g.add("Hero", 2000, 2000);
        g.camera.setFollowTarget(hero);
        g.frames(2);
        BufferedImage img = frame(g.scene, g.camera, W, H);
        check(near(img.getRGB(20, 15), Color.GREEN), "A screen-space panel is drawn at its screen spot while the camera is far away");

        BufferedImage worldOnly = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D wg = worldOnly.createGraphics();
        Camera atOrigin = new Camera(W, H);
        SceneRenderer.renderScene(wg, atOrigin, g.scene, new ArrayList<>(), true, W, H);
        wg.dispose();
        check(!near(worldOnly.getRGB(20, 15), Color.GREEN), "It is not drawn into the world as well");
    }

    private void testScreenSpaceUIScalesWithTheWindow() {
        Game g = new Game();
        UIShapeComponent panel = new UIShapeComponent();
        panel.screenSpace = true;
        panel.width = 40;
        panel.height = 20;
        panel.hexColor = "#0000FF";
        g.add("Panel", 100, 100, panel);
        g.frames(1);
        BufferedImage img = frame(g.scene, g.camera, W * 2, H * 2);
        check(near(img.getRGB(230, 215), Color.BLUE) && !near(img.getRGB(150, 150), Color.BLUE),
            "Screen-space UI is laid out in game pixels and scaled with the window");
    }
}
