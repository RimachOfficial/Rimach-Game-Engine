package testScripts;

import userScripts.BulletController;
import userScripts.CoinCollector;
import userScripts.EnemyAI;
import userScripts.HealthSystem;
import userScripts.MenuController;
import userScripts.PlayerController;
import userScripts.SampleScript;
import userScripts.SceneSwitcher;
import engine.GameObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@code src/userScripts/} scripts.
 * <p>
 * Tests field defaults, state transitions, and pure-logic methods
 * (HealthSystem is the primary script with verifiable behavior).
 * </p>
 *
 * <p>Usage from TestRunner:
 * <pre>{@code
 * TestUserScripts test = new TestUserScripts();
 * test.run();
 * List<String> results = test.getResults();
 * }</pre>
 * </p>
 */
public class TestUserScripts {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all userScript test cases and collects results.
     */
    public void run() {
        results.add("=== TestUserScripts ===");

        testHealthSystem_BasicDamage();
        testHealthSystem_Overkill();
        testHealthSystem_Heal();
        testHealthSystem_HealOverMax();
        testHealthSystem_DeathState();
        testHealthSystem_InvincibilityPreventsDamage();
        testHealthSystem_InvincibilityExpires();
        testHealthSystem_MaxHealthZero();
        testBulletController_Defaults();
        testBulletController_FireAndReset();
        testCoinCollector_Defaults();
        testEnemyAI_Defaults();
        testPlayerController_Defaults();
        testSampleScript_Defaults();
        testMenuController_Defaults();
        testSceneSwitcher_Defaults();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    /**
     * Returns the collected test result messages.
     */
    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // HealthSystem Tests
    // ==========================================

    /**
     * Verify that TakeDamage reduces health by the correct amount.
     */
    private void testHealthSystem_BasicDamage() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        hs.invincibilityDuration = 0f; // disable invincibility for deterministic test
        // Force EarlyUpdate to initialize currentHealth
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        assertEqual("HealthSystem: initial health equals maxHealth", 100, hs.currentHealth);

        // Take 30 damage → 70 remaining
        executeAndIgnoreErrors(() -> hs.TakeDamage(30));
        assertEqual("HealthSystem: health after 30 damage", 70, hs.currentHealth);

        // Take 20 more → 50 remaining
        executeAndIgnoreErrors(() -> hs.TakeDamage(20));
        assertEqual("HealthSystem: health after 50 total damage", 50, hs.currentHealth);
    }

    /**
     * Verify that damage exceeding current health clips to 0 and triggers death.
     */
    private void testHealthSystem_Overkill() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 50;
        hs.invincibilityDuration = 0f;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        assertEqual("HealthSystem: overkill start at 50", 50, hs.currentHealth);
        executeAndIgnoreErrors(() -> hs.TakeDamage(999));
        assertEqual("HealthSystem: overkill clips to 0", 0, hs.currentHealth);
        assertFalse("HealthSystem: dead after overkill", hs.isAlive());
    }

    /**
     * Verify that Heal restores health.
     */
    private void testHealthSystem_Heal() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        hs.invincibilityDuration = 0f;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        // Take 40 damage first
        executeAndIgnoreErrors(() -> hs.TakeDamage(40));
        assertEqual("HealthSystem: health after 40 damage", 60, hs.currentHealth);

        // Heal 15 → 75
        executeAndIgnoreErrors(() -> hs.Heal(15));
        assertEqual("HealthSystem: health after heal 15", 75, hs.currentHealth);
    }

    /**
     * Verify that healing does not exceed maxHealth.
     */
    private void testHealthSystem_HealOverMax() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        hs.invincibilityDuration = 0f;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        executeAndIgnoreErrors(() -> hs.TakeDamage(10));
        assertEqual("HealthSystem: health after 10 damage", 90, hs.currentHealth);

        executeAndIgnoreErrors(() -> hs.Heal(50));
        assertEqual("HealthSystem: heal does not exceed max", 100, hs.currentHealth);
    }

    /**
     * Verify that health reaching 0 sets isAlive to false.
     */
    private void testHealthSystem_DeathState() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 30;
        hs.invincibilityDuration = 0f;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        assertTrue("HealthSystem: alive at start", hs.isAlive());

        executeAndIgnoreErrors(() -> hs.TakeDamage(30));
        assertEqual("HealthSystem: health at 0 after lethal", 0, hs.currentHealth);
        assertFalse("HealthSystem: not alive after lethal", hs.isAlive());

        // Dead objects cannot be healed
        executeAndIgnoreErrors(() -> hs.Heal(10));
        assertEqual("HealthSystem: dead objects cannot be healed", 0, hs.currentHealth);
    }

    /**
     * Verify that invincibility frames prevent damage.
     */
    private void testHealthSystem_InvincibilityPreventsDamage() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        hs.invincibilityDuration = 1.0f;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        // First hit: 20 damage → 80
        executeAndIgnoreErrors(() -> hs.TakeDamage(20));
        assertEqual("HealthSystem: first hit 20 damage", 80, hs.currentHealth);

        // Second hit while invincible: should be blocked
        executeAndIgnoreErrors(() -> hs.TakeDamage(30));
        assertEqual("HealthSystem: invincibility blocks second hit", 80, hs.currentHealth);
    }

    /**
     * Verify that invincibility expires after the configured duration.
     */
    private void testHealthSystem_InvincibilityExpires() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        hs.invincibilityDuration = 0.1f; // very short
        GameObject dummy = new GameObject(0, 0, "Dummy");
        hs.EarlyUpdate(dummy);

        executeAndIgnoreErrors(() -> hs.TakeDamage(10));
        assertEqual("HealthSystem: first hit", 90, hs.currentHealth);

        // Simulate many frames (0.017s each) to expire invincibility
        for (int i = 0; i < 10; i++) {
            hs.EarlyUpdate(dummy);
        }

        // Second hit: should succeed
        executeAndIgnoreErrors(() -> hs.TakeDamage(20));
        assertEqual("HealthSystem: invincibility expired, second hit lands", 70, hs.currentHealth);
    }

    /**
     * Edge case: maxHealth = 0 should not cause issues.
     */
    private void testHealthSystem_MaxHealthZero() {
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 0;
        GameObject dummy = new GameObject(0, 0, "Dummy");
        // EarlyUpdate initializes currentHealth only if maxHealth > 0 and not dead
        // With maxHealth=0, currentHealth should remain 0
        hs.EarlyUpdate(dummy);
        assertEqual("HealthSystem: maxHealth=0 leaves currentHealth at 0", 0, hs.currentHealth);

        // TakeDamage and Heal should be no-ops
        executeAndIgnoreErrors(() -> hs.TakeDamage(10));
        assertEqual("HealthSystem: damage on 0 maxHealth is no-op", 0, hs.currentHealth);
        assertFalse("HealthSystem: isAlive false when maxHealth=0", hs.isAlive());

        executeAndIgnoreErrors(() -> hs.Heal(5));
        assertEqual("HealthSystem: heal on dead/zero is no-op", 0, hs.currentHealth);
    }

    // ==========================================
    // BulletController Tests
    // ==========================================

    private void testBulletController_Defaults() {
        BulletController bc = new BulletController();
        assertEqual("BulletController: default speed", 8, bc.speed);
        assertEqual("BulletController: default damage", 20, bc.damage);
        assertEqual("BulletController: default lifetime", 3.0f, bc.lifetime);
        assertEqual("BulletController: default hexColor", "#FFFF00", bc.hexColor);
    }

    private void testBulletController_FireAndReset() {
        BulletController bc = new BulletController();
        // fire() sets direction and target tag
        bc.fire(1, 0, "Enemy");
        // After fire, the isFired flag is true and direction is stored
        // We verify by checking the bullet's behavior: a GameObject with BulletController
        // should move in the +X direction when Update() is called
        GameObject bullet = new GameObject(100, 100, "TestBullet");
        bullet.Add_Script(bc);

        // Get position before update
        int xBefore = bullet.getGameObject_XPos();

        // Call Update — bullet should move right
        bc.Update(bullet);

        int xAfter = bullet.getGameObject_XPos();
        assertTrue("BulletController: moved right after fire", xAfter > xBefore);
        assertEqual("BulletController: moved by speed exactly", xBefore + 8, xAfter);

        // Reset should clear the state
        bc.reset();
        int xAfterReset = bullet.getGameObject_XPos();
        // After reset, isFired is false so Update won't move it
        bc.Update(bullet);
        assertEqual("BulletController: no movement after reset", xAfterReset, bullet.getGameObject_XPos());
    }

    // ==========================================
    // CoinCollector Tests
    // ==========================================

    private void testCoinCollector_Defaults() {
        CoinCollector cc = new CoinCollector();
        assertEqual("CoinCollector: default speed", 5, cc.speed);
        assertEqual("CoinCollector: default score", 0, cc.score);
        assertEqual("CoinCollector: default collectedMessage", "Coin Collected!", cc.collectedMessage);
        assertEqual("CoinCollector: default screenShakeIntencity", 0f, cc.screenShakeIntencity);
        assertEqual("CoinCollector: default screenShakeDuration", 0f, cc.screenShakeDuration);
    }

    // ==========================================
    // EnemyAI Tests
    // ==========================================

    private void testEnemyAI_Defaults() {
        EnemyAI ai = new EnemyAI();
        assertEqual("EnemyAI: default patrolSpeed", 2, ai.patrolSpeed);
        assertEqual("EnemyAI: default chaseSpeed", 4, ai.chaseSpeed);
        assertEqual("EnemyAI: default detectionRange", 150f, ai.detectionRange);
        assertEqual("EnemyAI: default contactDamage", 10, ai.contactDamage);
        assertTrue("EnemyAI: default showDetectionRadius", ai.showDetectionRadius);
        assertEqual("EnemyAI: default playerObjectName", "Player", ai.playerObjectName);
        assertEqual("EnemyAI: default patrolTileRange", 3, ai.patrolTileRange);
    }

    // ==========================================
    // PlayerController Tests
    // ==========================================

    private void testPlayerController_Defaults() {
        PlayerController pc = new PlayerController();
        assertEqual("PlayerController: default speed", 5, pc.speed);
        assertEqual("PlayerController: default sprintSpeed", 8, pc.sprintSpeed);
        assertNotNull("PlayerController: default labelColor", pc.labelColor);
    }

    // ==========================================
    // SampleScript Tests
    // ==========================================

    private void testSampleScript_Defaults() {
        SampleScript ss = new SampleScript();
        assertEqual("SampleScript: default message", "Hello World", ss.message);
        assertEqual("SampleScript: default speed", 10, ss.speed);
    }

    // ==========================================
    // MenuController Tests
    // ==========================================

    private void testMenuController_Defaults() {
        MenuController mc = new MenuController();
        assertEqual("MenuController: default overlayHexColor", "#000000", mc.overlayHexColor);
    }

    // ==========================================
    // SceneSwitcher Tests
    // ==========================================

    private void testSceneSwitcher_Defaults() {
        SceneSwitcher ss = new SceneSwitcher();
        assertEqual("SceneSwitcher: default targetScenePath", "scenes/next_level_scene.json", ss.targetScenePath);
        assertTrue("SceneSwitcher: default saveBeforeSwitch", ss.saveBeforeSwitch);
        assertTrue("SceneSwitcher: default triggerOnCollision", ss.triggerOnCollision);
        assertEqual("SceneSwitcher: default playerObjectName", "Player", ss.playerObjectName);
        assertEqual("SceneSwitcher: default portalHexColor", "#00FF88", ss.portalHexColor);
    }

    // ==========================================
    // RUNNABLE WRAPPER
    // ==========================================

    /**
     * Executes a lambda, swallowing any exception it might throw.
     * This is needed because HealthSystem methods call ConsolePanel.writeLine()
     * which fails in headless (CLI) environments.
     */
    private void executeAndIgnoreErrors(Runnable r) {
        try {
            r.run();
        } catch (Exception e) {
            // Swallow — the test verifies field values after execution,
            // which are set before ConsolePanel calls.
        }
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected true)");
            failed++;
        }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected false)");
            failed++;
        }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected.equals(actual)) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")");
            failed++;
        }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected non-null)");
            failed++;
        }
    }
}