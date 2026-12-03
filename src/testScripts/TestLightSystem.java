package testScripts;

import components.LightComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.LightSystem;
import engine.GameObject;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@link LightComponent} and {@link LightSystem}.
 * <p>
 * Tests field defaults, flicker calculation, ambient level clamping,
 * light registration/clear cycle, and behaviour with no lights or
 * full daylight.
 * </p>
 *
 * <p>Usage from TestRunner:
 * <pre>{@code
 * TestLightSystem test = new TestLightSystem();
 * test.run();
 * List<String> results = test.getResults();
 * }</pre>
 * </p>
 */
public class TestLightSystem {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestLightSystem ===");

        // LightComponent defaults
        testLightComponent_Defaults();
        testLightComponent_EffectiveRadius_NoFlicker();
        testLightComponent_EffectiveRadius_Flicker();
        testLightComponent_EffectiveRadius_FlickerZeroAmount();
        testLightComponent_EffectiveRadius_FlickerZeroSpeed();
        testLightComponent_GetRenderOrder();

        // LightSystem ambient API
        testLightSystem_AmbientDefault();
        testLightSystem_AmbientClamp();
        testLightSystem_AmbientSet();

        // LightSystem registration
        testLightSystem_ClearLights();
        testLightSystem_RegisterLight();
        testLightSystem_RegisterLightNull();
        testLightSystem_RegisterMultiple();

        // Prepared lights: built once, reused every frame
        testLightIsPreparedOnceWhileStill();
        testCameraMovesDoNotRebuildLights();
        testFlickerChangesBrightnessNotSize();
        testMovingALightRebuildsIt();
        testMovingAWallRebuildsTheLightsThatSeeIt();
        testLightingStillLooksRight();
        testLightingFrameBudget();
        testLightingWhileTheGameLoopRefillsColliders();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    // ==========================================
    // PREPARED LIGHTS
    // ==========================================

    private static final int VIEW_W = 640, VIEW_H = 360;

    /** Draws one lighting frame over a white image and returns it. */
    private static BufferedImage lightFrame(Camera cam, GameObject... lamps) {
        BufferedImage img = new BufferedImage(VIEW_W, VIEW_H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, VIEW_W, VIEW_H);
            for (GameObject lamp : lamps) {
                LightSystem.registerLight(lamp.GetComponent(LightComponent.class), lamp);
            }
            LightSystem.render(g, VIEW_W, VIEW_H, cam);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static GameObject lamp(int x, int y, float radius, boolean shadows) {
        GameObject obj = new GameObject(x, y, "Lamp");
        LightComponent light = new LightComponent();
        light.radius = radius;
        light.castShadows = shadows;
        obj.Add_Script(light);
        return obj;
    }

    private static int brightness(BufferedImage img, int x, int y) {
        int rgb = img.getRGB(x, y);
        return ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
    }

    /** A collision system holding one solid wall, as the game loop would fill it. */
    private static CollisionSystem wallAt(GameObject wall, int w, int h) {
        CollisionSystem cs = new CollisionSystem();
        cs.registerCollider(wall, new engine.math.BoundingBox(
            wall.getGameObject_XPos(), wall.getGameObject_YPos(), w, h), false);
        return cs;
    }

    private void testLightIsPreparedOnceWhileStill() {
        LightSystem.setAmbientLevel(0.2f);
        LightSystem.setCollisionSystem(null);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject lamp = lamp(200, 150, 120, false);
        int before = LightSystem.getLightBuilds();
        for (int i = 0; i < 5; i++) lightFrame(cam, lamp);
        assertEqual("Lights: a still light is prepared once over five frames",
            1, LightSystem.getLightBuilds() - before);
        LightSystem.setAmbientLevel(1f);
    }

    private void testCameraMovesDoNotRebuildLights() {
        LightSystem.setAmbientLevel(0.2f);
        LightSystem.setCollisionSystem(null);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        cam.setSmoothSpeed(1f);
        GameObject target = new GameObject(320, 180, "Target");
        cam.setFollowTarget(target);
        engine.EngineContext.setDeltaSec(1f / 60f);
        cam.update();
        GameObject lamp = lamp(300, 200, 120, false);
        lightFrame(cam, lamp);
        int before = LightSystem.getLightBuilds();
        for (int i = 0; i < 5; i++) {
            target.setGameObject_XPos(320 + i * 17);
            cam.update();
            lightFrame(cam, lamp);
        }
        assertEqual("Lights: scrolling the camera reuses the prepared light",
            0, LightSystem.getLightBuilds() - before);
        LightSystem.setAmbientLevel(1f);
    }

    private void testFlickerChangesBrightnessNotSize() {
        LightComponent lc = new LightComponent();
        lc.radius = 200f;
        lc.flicker = true;
        lc.flickerAmount = 0.2f;
        lc.flickerSpeed = 40f;
        float lo = 2f, hi = -1f;
        for (int i = 0; i < 12; i++) {
            assertEqual("Lights: a flickering light keeps its size", 200f, lc.getEffectiveRadius());
            float k = lc.getEffectiveIntensity();
            lo = Math.min(lo, k);
            hi = Math.max(hi, k);
            try { Thread.sleep(9); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        assertTrue("Lights: a flickering light changes brightness (" + lo + " .. " + hi + ")",
            hi - lo > 0.02f && lo >= 0.8f * lc.intensity - 0.001f && hi <= lc.intensity + 0.001f);

        LightSystem.setAmbientLevel(0.2f);
        LightSystem.setCollisionSystem(null);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject lamp = lamp(200, 150, 120, false);
        LightComponent light = lamp.GetComponent(LightComponent.class);
        light.flicker = true;
        light.flickerAmount = 0.2f;
        light.flickerSpeed = 40f;
        lightFrame(cam, lamp);
        int before = LightSystem.getLightBuilds();
        for (int i = 0; i < 4; i++) {
            try { Thread.sleep(9); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            lightFrame(cam, lamp);
        }
        assertEqual("Lights: flicker reuses the prepared light", 0, LightSystem.getLightBuilds() - before);
        LightSystem.setAmbientLevel(1f);
    }

    private void testMovingALightRebuildsIt() {
        LightSystem.setAmbientLevel(0.2f);
        LightSystem.setCollisionSystem(null);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject lamp = lamp(200, 150, 120, false);
        lightFrame(cam, lamp);
        int before = LightSystem.getLightBuilds();
        lamp.setGameObject_XPos(260);
        BufferedImage img = lightFrame(cam, lamp);
        assertEqual("Lights: a light without shadows looks the same anywhere, so moving it reuses it",
            0, LightSystem.getLightBuilds() - before);
        assertTrue("Lights: the moved light shines where it now is",
            brightness(img, 260, 150) > brightness(img, 140, 150) + 60);

        GameObject wall = new GameObject(400, 100, "Wall");
        LightSystem.setCollisionSystem(wallAt(wall, 20, 60));
        GameObject shadowLamp = lamp(300, 150, 160, true);
        lightFrame(cam, shadowLamp);
        before = LightSystem.getLightBuilds();
        shadowLamp.setGameObject_XPos(330);
        lightFrame(cam, shadowLamp);
        assertEqual("Lights: moving a shadow-casting light shades it again", 1, LightSystem.getLightBuilds() - before);
        LightSystem.setCollisionSystem(null);
        LightSystem.setAmbientLevel(1f);
    }

    private void testMovingAWallRebuildsTheLightsThatSeeIt() {
        LightSystem.setAmbientLevel(0.1f);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject wall = new GameObject(260, 120, "Wall");
        LightSystem.setCollisionSystem(wallAt(wall, 20, 60));
        GameObject lamp = lamp(200, 150, 160, true);
        lightFrame(cam, lamp);
        int before = LightSystem.getLightBuilds();
        lightFrame(cam, lamp);
        assertEqual("Lights: a still wall reuses the prepared light", 0, LightSystem.getLightBuilds() - before);
        wall.setGameObject_YPos(40);
        LightSystem.setCollisionSystem(wallAt(wall, 20, 60));
        lightFrame(cam, lamp);
        assertEqual("Lights: moving a wall in a light's reach prepares it again",
            1, LightSystem.getLightBuilds() - before);
        LightSystem.setCollisionSystem(null);
        LightSystem.setAmbientLevel(1f);
    }

    private void testLightingStillLooksRight() {
        LightSystem.setAmbientLevel(0.1f);
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject wall = new GameObject(260, 120, "Wall");
        LightSystem.setCollisionSystem(wallAt(wall, 20, 60));
        GameObject lamp = lamp(200, 150, 160, true);
        BufferedImage img = lightFrame(cam, lamp);
        int lit = brightness(img, 230, 150);
        int shadow = brightness(img, 310, 150);
        int open = brightness(img, 200, 90);
        int dark = brightness(img, 600, 330);
        assertTrue("Lights: the area near a light is bright (" + lit + ")", lit > 450);
        assertTrue("Lights: behind a wall stays dark (" + shadow + " vs open " + open + ")",
            shadow < 120 && open > shadow + 200);
        assertTrue("Lights: far from any light is as dark as the ambient level (" + dark + ")",
            Math.abs(dark - 3 * 26) <= 12);
        LightSystem.setCollisionSystem(null);
        LightSystem.setAmbientLevel(1f);
    }

    /**
     * The game loop clears and refills the collision system every tick, on its
     * own thread, holding the scene lock. Lighting runs on the paint thread
     * and reads the same colliders for shadows. Seen on the tablet as
     * "Cannot read field box" in CollisionSystem.getEntriesInRadius.
     */
    private void testLightingWhileTheGameLoopRefillsColliders() {
        LightSystem.setAmbientLevel(0.2f);
        CollisionSystem cs = new CollisionSystem();
        LightSystem.setCollisionSystem(cs);
        GameObject[] walls = new GameObject[40];
        for (int i = 0; i < walls.length; i++) walls[i] = new GameObject(100 + (i % 10) * 30, 60 + (i / 10) * 60, "Wall " + i);
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        Thread gameLoop = new Thread(() -> {
            int tick = 0;
            while (!stop.get()) {
                java.util.concurrent.locks.ReentrantLock lock = engine.EngineContext.getSceneLock();
                lock.lock();
                try {
                    cs.clear();
                    for (GameObject w : walls) {
                        cs.registerCollider(w, new engine.math.BoundingBox(
                            w.getGameObject_XPos() + (tick % 3), w.getGameObject_YPos(), 20, 40), false);
                    }
                } finally {
                    lock.unlock();
                }
                tick++;
            }
        }, "TestGameLoop");
        gameLoop.start();
        Camera cam = new Camera(VIEW_W, VIEW_H);
        GameObject a = lamp(200, 150, 200, true), b = lamp(400, 200, 200, true);
        Throwable failure = null;
        try {
            long end = System.currentTimeMillis() + 2500;
            while (System.currentTimeMillis() < end) lightFrame(cam, a, b);
        } catch (RuntimeException e) {
            failure = e;
        } finally {
            stop.set(true);
            try { gameLoop.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        assertTrue("Lights: shadows can be drawn while the game loop refills the colliders"
            + (failure != null ? " (" + failure + ")" : ""), failure == null);
        LightSystem.setCollisionSystem(null);
        LightSystem.setAmbientLevel(1f);
    }

    /** Best average time of a lighting frame over a few rounds. */
    private static double lightingFrameMillis(BufferedImage img, Camera cam, GameObject[] lamps,
                                              boolean forgetEachFrame) {
        long best = Long.MAX_VALUE;
        for (int round = 0; round < 4; round++) {
            long start = System.nanoTime();
            for (int f = 0; f < 20; f++) {
                if (forgetEachFrame) LightSystem.forgetPreparedLights();
                Graphics2D g = img.createGraphics();
                try {
                    for (GameObject lampObj : lamps) {
                        LightSystem.registerLight(lampObj.GetComponent(LightComponent.class), lampObj);
                    }
                    LightSystem.render(g, img.getWidth(), img.getHeight(), cam);
                } finally {
                    g.dispose();
                }
            }
            best = Math.min(best, (System.nanoTime() - start) / 20);
        }
        return best / 1_000_000.0;
    }

    /**
     * The demo's busiest view at the engine's default game resolution
     * (768x432): ten lights on screen, six of them flickering torches that
     * cast shadows from walls.
     */
    private void testLightingFrameBudget() {
        int w = 768, h = 432;
        LightSystem.setAmbientLevel(0.3f);
        CollisionSystem cs = new CollisionSystem();
        for (int i = 0; i < 8; i++) {
            GameObject wall = new GameObject(40 + i * 95, 120 + (i % 3) * 80, "Wall " + i);
            cs.registerCollider(wall, new engine.math.BoundingBox(
                wall.getGameObject_XPos(), wall.getGameObject_YPos(), 32, 96), false);
        }
        LightSystem.setCollisionSystem(cs);
        Camera cam = new Camera(w, h);
        List<GameObject> lamps = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            GameObject torch = lamp(60 + i * 130, 70 + (i % 2) * 290, 220, true);
            LightComponent l = torch.GetComponent(LightComponent.class);
            l.flicker = true;
            l.flickerAmount = 0.12f;
            l.flickerSpeed = 7f;
            l.intensity = 0.8f;
            lamps.add(torch);
        }
        for (int i = 0; i < 4; i++) {
            GameObject gem = lamp(120 + i * 170, 220, 70, false);
            gem.GetComponent(LightComponent.class).intensity = 0.55f;
            lamps.add(gem);
        }
        GameObject[] all = lamps.toArray(new GameObject[0]);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        double reused = lightingFrameMillis(img, cam, all, false);
        double rebuilt = lightingFrameMillis(img, cam, all, true);
        // Relative, so it holds on any machine: the handheld is several times
        // slower than a desktop, but so is shading every light every frame.
        assertTrue(String.format("Lights: reusing prepared lights makes a frame at least 2.5x cheaper"
                + " than shading every light every frame (%.2f ms vs %.2f ms)", reused, rebuilt),
            reused * 2.5 < rebuilt);
        LightSystem.setCollisionSystem(null);
        LightSystem.setAmbientLevel(1f);
    }

    // ==========================================
    // LightComponent Tests
    // ==========================================

    private void testLightComponent_Defaults() {
        LightComponent lc = new LightComponent();
        assertEqual("LightComponent: default radius", 200f, lc.radius);
        assertEqual("LightComponent: default intensity", 1.0f, lc.intensity);
        assertEqual("LightComponent: default color", Color.WHITE, lc.color);
        assertFalse("LightComponent: default flicker", lc.flicker);
        assertEqual("LightComponent: default flickerSpeed", 5f, lc.flickerSpeed);
        assertEqual("LightComponent: default flickerAmount", 0.1f, lc.flickerAmount);
    }

    private void testLightComponent_EffectiveRadius_NoFlicker() {
        LightComponent lc = new LightComponent();
        lc.radius = 150f;
        lc.flicker = false;
        assertEqual("LightComponent: no flicker returns radius", 150f, lc.getEffectiveRadius());

        // Even with flicker enabled but zero amount/speed, should return radius
        lc.flicker = true;
        lc.flickerAmount = 0f;
        assertEqual("LightComponent: flicker zero amount returns radius", 150f, lc.getEffectiveRadius());

        lc.flickerAmount = 0.1f;
        lc.flickerSpeed = 0f;
        assertEqual("LightComponent: flicker zero speed returns radius", 150f, lc.getEffectiveRadius());
    }

    private void testLightComponent_EffectiveRadius_Flicker() {
        LightComponent lc = new LightComponent();
        lc.radius = 200f;
        lc.flicker = true;
        lc.flickerAmount = 0.1f;
        lc.flickerSpeed = 5f;

        // Flicker varies radius by ±10% of 200 = ±20, so result in [180, 220]
        float r = lc.getEffectiveRadius();
        assertTrue("LightComponent: flicker radius >= 180", r >= 180f);
        assertTrue("LightComponent: flicker radius <= 220", r <= 220f);

        // Also verify it changes over time (two calls should differ after a delay)
        try { Thread.sleep(50); } catch (InterruptedException e) {}
        float r2 = lc.getEffectiveRadius();
        // With speed=5 and 50ms delay, phase changes by 0.25 rad, so sin changes
        // but radius *should* stay within [180,220]
        assertTrue("LightComponent: flicker radius 2 >= 180", r2 >= 180f);
        assertTrue("LightComponent: flicker radius 2 <= 220", r2 <= 220f);
    }

    private void testLightComponent_EffectiveRadius_FlickerZeroAmount() {
        LightComponent lc = new LightComponent();
        lc.radius = 100f;
        lc.flicker = true;
        lc.flickerAmount = 0f; // no variation
        lc.flickerSpeed = 10f;
        assertEqual("LightComponent: flicker zero amount = radius", 100f, lc.getEffectiveRadius());
    }

    private void testLightComponent_EffectiveRadius_FlickerZeroSpeed() {
        LightComponent lc = new LightComponent();
        lc.radius = 100f;
        lc.flicker = true;
        lc.flickerAmount = 0.2f;
        lc.flickerSpeed = 0f; // no phase change → sin is constant around 0, but guarded
        assertEqual("LightComponent: flicker zero speed = radius", 100f, lc.getEffectiveRadius());
    }

    private void testLightComponent_GetRenderOrder() {
        LightComponent lc = new LightComponent();
        assertEqual("LightComponent: getRenderOrder is MAX_VALUE", Integer.MAX_VALUE, lc.getRenderOrder());
    }

    // ==========================================
    // LightSystem Tests
    // ==========================================

    private void testLightSystem_AmbientDefault() {
        // Reset to known state
        LightSystem.setAmbientLevel(1.0f);
        assertEqual("LightSystem: default ambientLevel", 1.0f, LightSystem.getAmbientLevel());
    }

    private void testLightSystem_AmbientClamp() {
        LightSystem.setAmbientLevel(2.0f);
        assertEqual("LightSystem: clamp above 1.0", 1.0f, LightSystem.getAmbientLevel());

        LightSystem.setAmbientLevel(-1.0f);
        assertEqual("LightSystem: clamp below 0.0", 0.0f, LightSystem.getAmbientLevel());

        LightSystem.setAmbientLevel(0.5f);
        assertEqual("LightSystem: set to 0.5", 0.5f, LightSystem.getAmbientLevel());

        // Reset
        LightSystem.setAmbientLevel(1.0f);
    }

    private void testLightSystem_AmbientSet() {
        LightSystem.setAmbientLevel(0.3f);
        assertEqual("LightSystem: set to 0.3", 0.3f, LightSystem.getAmbientLevel());
        LightSystem.setAmbientLevel(1.0f);
    }

    private void testLightSystem_ClearLights() {
        LightSystem.clearLights();
        // No direct way to check internal list, but register + clear should work
        LightComponent lc = new LightComponent();
        GameObject dummy = new GameObject(0, 0, "dummy");
        LightSystem.registerLight(lc, dummy);
        LightSystem.clearLights();
        // After clear, re-register should work without errors
        LightSystem.registerLight(lc, dummy);
        LightSystem.clearLights();
        assertTrue("LightSystem: clear+register no exception", true);
    }

    private void testLightSystem_RegisterLight() {
        LightSystem.clearLights();
        LightComponent lc = new LightComponent();
        GameObject dummy = new GameObject(0, 0, "dummy");
        LightSystem.registerLight(lc, dummy);
        // No easy way to read the list from tests, but it shouldn't throw
        assertTrue("LightSystem: register light no exception", true);
        LightSystem.clearLights();
    }

    private void testLightSystem_RegisterLightNull() {
        LightSystem.clearLights();
        // Should not throw (both null args are silently ignored)
        LightSystem.registerLight(null, null);
        assertTrue("LightSystem: register null light no exception", true);
    }

    private void testLightSystem_RegisterMultiple() {
        LightSystem.clearLights();
        LightComponent a = new LightComponent();
        LightComponent b = new LightComponent();
        GameObject dummy = new GameObject(0, 0, "dummy");
        LightSystem.registerLight(a, dummy);
        LightSystem.registerLight(b, dummy);
        // No exceptions
        assertTrue("LightSystem: register multiple lights no exception", true);
        LightSystem.clearLights();
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")");
            failed++;
        }
    }

    private void assertTrue(String label, boolean condition) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }
}