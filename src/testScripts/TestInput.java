package testScripts;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.ScriptObject;

/**
 * Keys reach scripts however short the press. A key tapped between two game
 * loop ticks (a quick tap, a touch keyboard, a slow frame) still counts.
 */
public class TestInput {

    private static final float DT = 1f / 60f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private final javax.swing.JPanel source = new javax.swing.JPanel();

    public void run() {
        results.add("=== TestInput ===");
        testATapBetweenFramesIsSeenAsDownForOneFrame();
        testAPressIsReportedOnceForOneFrame();
        testHoldingAKeyReportsOnePress();
        testAPressDuringAFrameIsNotLost();
        testScriptsInTheGameLoopSeeATap();
        testAHeldKeyStaysDown();
        results.add("TestInput: " + passed + " passed, " + failed + " failed");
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

    private void press(InputManager in, int code) {
        in.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private void release(InputManager in, int code) {
        in.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private void testATapBetweenFramesIsSeenAsDownForOneFrame() {
        InputManager in = new InputManager();
        in.beginFrame();
        press(in, KeyEvent.VK_R);
        release(in, KeyEvent.VK_R);
        in.beginFrame();
        check(in.isKeyDown(KeyEvent.VK_R), "A key tapped between two frames is down in the next frame");
        in.beginFrame();
        check(!in.isKeyDown(KeyEvent.VK_R), "...and up again in the frame after");
    }

    private void testAPressIsReportedOnceForOneFrame() {
        InputManager in = new InputManager();
        in.beginFrame();
        press(in, KeyEvent.VK_SPACE);
        release(in, KeyEvent.VK_SPACE);
        in.beginFrame();
        check(in.wasKeyPressed(KeyEvent.VK_SPACE), "A press is reported in the next frame");
        check(in.wasKeyPressed(KeyEvent.VK_SPACE), "Asking twice in the same frame gives the same answer");
        in.beginFrame();
        check(!in.wasKeyPressed(KeyEvent.VK_SPACE), "A press is reported for one frame only");
    }

    private void testHoldingAKeyReportsOnePress() {
        InputManager in = new InputManager();
        in.beginFrame();
        press(in, KeyEvent.VK_R);
        in.beginFrame();
        boolean first = in.wasKeyPressed(KeyEvent.VK_R);
        // Keyboard auto-repeat sends more presses while the key is held
        press(in, KeyEvent.VK_R);
        press(in, KeyEvent.VK_R);
        in.beginFrame();
        check(first && !in.wasKeyPressed(KeyEvent.VK_R) && in.isKeyDown(KeyEvent.VK_R),
            "Holding a key (with auto-repeat) is one press, and the key stays down");
        release(in, KeyEvent.VK_R);
        press(in, KeyEvent.VK_R);
        in.beginFrame();
        check(in.wasKeyPressed(KeyEvent.VK_R), "Letting go and pressing again is a new press");
    }

    private void testAPressDuringAFrameIsNotLost() {
        InputManager in = new InputManager();
        in.beginFrame();
        boolean before = in.wasKeyPressed(KeyEvent.VK_E);
        press(in, KeyEvent.VK_E); // arrives while scripts of this frame run
        release(in, KeyEvent.VK_E);
        boolean sameFrame = in.wasKeyPressed(KeyEvent.VK_E);
        in.beginFrame();
        check(!before && !sameFrame && in.wasKeyPressed(KeyEvent.VK_E),
            "A press that arrives mid-frame is reported in the next frame, all at once");
    }

    /** Counts frames in which R was pressed. */
    private static final class RWatcher implements ScriptObject {
        int pressedFrames;
        int downFrames;
        @Override public void Update(GameObject parent) {
            InputManager in = InputManager.getCurrent();
            if (in.wasKeyPressed(KeyEvent.VK_R)) pressedFrames++;
            if (in.isKeyDown(KeyEvent.VK_R)) downFrames++;
        }
        @Override public void Render(Graphics2D g2, GameObject parent) {}
    }

    private void testScriptsInTheGameLoopSeeATap() {
        Scene scene = new Scene();
        GameObject obj = new GameObject(0, 0, "Watcher");
        RWatcher watcher = new RWatcher();
        obj.Add_Script(watcher);
        scene.Add_GameObjects(obj);
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, scene);
        Camera cam = new Camera(320, 240);
        InputManager in = new InputManager();
        GameLoopRunner.tick(DT, cam, cs, scene, in);
        press(in, KeyEvent.VK_R);
        release(in, KeyEvent.VK_R);
        for (int i = 0; i < 3; i++) GameLoopRunner.tick(DT, cam, cs, scene, in);
        check(watcher.pressedFrames == 1 && watcher.downFrames == 1,
            "A script in the game loop sees a quick tap exactly once ("
                + watcher.pressedFrames + " presses, " + watcher.downFrames + " frames down)");
        InputManager.setCurrent(null);
    }

    private void testAHeldKeyStaysDown() {
        InputManager in = new InputManager();
        press(in, KeyEvent.VK_D);
        in.beginFrame();
        in.beginFrame();
        in.beginFrame();
        check(in.isKeyDown(KeyEvent.VK_D), "A held key stays down across frames");
        release(in, KeyEvent.VK_D);
        in.beginFrame();
        check(!in.isKeyDown(KeyEvent.VK_D), "A released key is up in the next frame");
    }
}
