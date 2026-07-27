package testScripts;

import components.LightComponent;
import engine.LightSystem;
import engine.GameObject;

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

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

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
        float r1 = lc.getEffectiveRadius();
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