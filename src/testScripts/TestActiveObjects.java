package testScripts;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import components.LightComponent;
import components.UIColliderComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.LightSystem;
import engine.Scene;
import engine.SceneRenderer;
import engine.SceneUpdater;
import engine.ScriptObject;

/**
 * What switching a GameObject off means: an inactive object, and everything
 * under it, is not updated, not drawn, does not collide and does not light
 * the scene. Switching it back on brings all of that back.
 * <p>
 * These drive real engine frames ({@link SceneUpdater} and
 * {@link SceneRenderer}), not flags.
 * </p>
 */
public class TestActiveObjects {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestActiveObjects ===");
        testActiveInHierarchy();
        testInactiveObjectsAreNotUpdated();
        testChildrenOfInactiveObjectsAreNotUpdated();
        testInactiveObjectsAreNotDrawn();
        testInactiveObjectsDoNotCollide();
        testInactiveLightsDoNotLight();
        testReactivatingBringsEverythingBack();
        results.add("TestActiveObjects: " + passed + " passed, " + failed + " failed");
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

    /** Counts every lifecycle call it receives. */
    private static final class Counter implements ScriptObject {
        int early, fixed, update, late, render;
        @Override public void EarlyUpdate(GameObject parent) { early++; }
        @Override public void FixedUpdate(GameObject parent) { fixed++; }
        @Override public void Update(GameObject parent) { update++; }
        @Override public void LateUpdate(GameObject parent) { late++; }
        @Override public void Render(Graphics2D g2, GameObject parent) { render++; }
        int updates() { return early + fixed + update + late; }
    }

    private static UIColliderComponent collider(int w, int h) {
        UIColliderComponent c = new UIColliderComponent();
        c.width = w;
        c.height = h;
        c.showDebug = false;
        return c;
    }

    private static CollisionSystem frame(Scene scene) {
        return frame(scene, new CollisionSystem());
    }

    private static CollisionSystem frame(Scene scene, CollisionSystem cs) {
        EngineContext.initialize(cs, scene);
        EngineContext.setDeltaSec(1f / 60f);
        SceneUpdater.updateFrame(cs, scene);
        return cs;
    }

    private static void draw(Scene scene) {
        BufferedImage img = new BufferedImage(320, 240, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            Camera cam = new Camera(320, 240);
            SceneRenderer.renderScene(g, cam, scene, new ArrayList<>(), true, 320, 240);
        } finally {
            g.dispose();
        }
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testActiveInHierarchy() {
        GameObject parent = new GameObject(0, 0, "Parent");
        GameObject child = new GameObject(0, 0, "Child");
        parent.addChild(child);
        check(child.isActiveInHierarchy(), "A child of an active parent is active in the hierarchy");
        parent.setActive(false);
        check(child.isActive() && !child.isActiveInHierarchy(),
            "A child of an inactive parent keeps its own flag but is inactive in the hierarchy");
    }

    private void testInactiveObjectsAreNotUpdated() {
        Scene scene = new Scene();
        GameObject on = new GameObject(0, 0, "On");
        GameObject off = new GameObject(0, 0, "Off");
        Counter onC = new Counter(), offC = new Counter();
        on.Add_Script(onC);
        off.Add_Script(offC);
        scene.Add_GameObjects(on);
        scene.Add_GameObjects(off);
        off.setActive(false);
        frame(scene);
        check(onC.updates() == 4, "An active object gets all four update phases in a frame");
        check(offC.updates() == 0, "An inactive object gets no update phases (" + offC.updates() + ")");
    }

    private void testChildrenOfInactiveObjectsAreNotUpdated() {
        Scene scene = new Scene();
        GameObject parent = new GameObject(0, 0, "Parent");
        GameObject child = new GameObject(0, 0, "Child");
        Counter childC = new Counter();
        child.Add_Script(childC);
        scene.Add_GameObjects(parent);
        scene.Add_GameObjects(child, parent);
        parent.setActive(false);
        frame(scene);
        check(childC.updates() == 0, "Children of an inactive object are not updated either");
    }

    private void testInactiveObjectsAreNotDrawn() {
        Scene scene = new Scene();
        GameObject on = new GameObject(10, 10, "On");
        GameObject off = new GameObject(10, 10, "Off");
        GameObject offChild = new GameObject(10, 10, "OffChild");
        Counter onC = new Counter(), offC = new Counter(), childC = new Counter();
        on.Add_Script(onC);
        off.Add_Script(offC);
        offChild.Add_Script(childC);
        scene.Add_GameObjects(on);
        scene.Add_GameObjects(off);
        scene.Add_GameObjects(offChild, off);
        off.setActive(false);
        draw(scene);
        check(onC.render == 1, "An active object is drawn");
        check(offC.render == 0 && childC.render == 0,
            "An inactive object and its children are not drawn (" + offC.render + ", " + childC.render + ")");
    }

    private void testInactiveObjectsDoNotCollide() {
        Scene scene = new Scene();
        GameObject mover = new GameObject(100, 100, "Mover");
        mover.Add_Script(collider(20, 20));
        GameObject gone = new GameObject(105, 105, "Gone");
        gone.Add_Script(collider(20, 20));
        scene.Add_GameObjects(mover);
        scene.Add_GameObjects(gone);
        CollisionSystem cs = frame(scene);
        check(cs.getOverlapping(mover).contains(gone), "Two active colliders overlap");
        gone.setActive(false);
        frame(scene, cs);
        check(!cs.getOverlapping(mover).contains(gone),
            "An inactive object's collider is not in the collision system");
    }

    private void testInactiveLightsDoNotLight() {
        Scene scene = new Scene();
        GameObject lamp = new GameObject(50, 50, "Lamp");
        lamp.Add_Script(new LightComponent());
        scene.Add_GameObjects(lamp);
        LightSystem.clearLights();
        draw(scene);
        check(LightSystem.getRegisteredLightCount() == 1, "An active light registers while drawing");
        LightSystem.clearLights();
        lamp.setActive(false);
        draw(scene);
        check(LightSystem.getRegisteredLightCount() == 0, "An inactive light does not light the scene");
        LightSystem.clearLights();
    }

    private void testReactivatingBringsEverythingBack() {
        Scene scene = new Scene();
        GameObject obj = new GameObject(0, 0, "Obj");
        Counter c = new Counter();
        obj.Add_Script(c);
        scene.Add_GameObjects(obj);
        obj.setActive(false);
        frame(scene);
        draw(scene);
        obj.setActive(true);
        frame(scene);
        draw(scene);
        check(c.updates() == 4 && c.render == 1, "Switching an object back on updates and draws it again");
    }
}
