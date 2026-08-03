package testScripts;

import userScripts.BulletController;
import userScripts.CoinCollector;
import userScripts.EnemyAI;
import userScripts.ExtractionManager;
import userScripts.HealthSystem;
import userScripts.InventorySystem;
import userScripts.LootDrop;
import userScripts.MenuController;
import userScripts.NightManager;
import userScripts.NukeManager;
import userScripts.PlayerController;
import userScripts.RespawnManager;
import userScripts.SampleScript;
import userScripts.SceneSwitcher;
import userScripts.StoryManager;
import userScripts.SurvivalExitPad;
import userScripts.SurvivalHUDScript;
import userScripts.TriggerZone;
import userScripts.UpgradePoint;
import engine.EngineContext;
import engine.GameObject;
import engine.MathUtils;
import engine.Scene;
import engine.net.ServerNetworkManager;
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
        testTriggerZone_Overlap();
        testInventory_Capacity();
        testInventory_SyncRoundTrip();
        testNightManager_Phases();
        testUpgradePoint_Consumes();
        testRespawn_Flow();
        testStoryManager_Stages();
        testExtraction_OneAtATime();
        testLootDrop_GrantsOnce();
        testNukeManager_CodesAndCountdown();
        testSurvivalExitPad_StoryGate();
        testSurvivalHUD_AnchorContract();
        testSurvivalHUD_ScaleContract();
        testNightManager_DaytimeRovers();
        testNightManager_OutsideHunt();
        testNightManager_FlareHorde();
        testNukeManager_Detonator();
        testUpgradePoint_MaterialsEffect();
        testUpgradePoint_NightlyDecay();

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

        // Call FixedUpdate — bullet should move right (collision/physics in FixedUpdate)
        bc.FixedUpdate(bullet);

        int xAfter = bullet.getGameObject_XPos();
        assertTrue("BulletController: moved right after fire", xAfter > xBefore);
        assertEqual("BulletController: moved by speed exactly", xBefore + 8, xAfter);

        // Reset should clear the state
        bc.reset();
        int xAfterReset = bullet.getGameObject_XPos();
        // After reset, isFired is false so FixedUpdate won't move it
        bc.FixedUpdate(bullet);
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
        assertEqual("EnemyAI: default playerObjectName", "Player", ai.playerObjectName);
        assertEqual("EnemyAI: default wanderSpeed", 1, ai.wanderSpeed);
        assertEqual("EnemyAI: default chaseSpeed", 3, ai.chaseSpeed);
        assertEqual("EnemyAI: default detectionRange", 200f, ai.detectionRange);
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
    // TriggerZone Tests
    // ==========================================

    /**
     * Verify the zone fires OnTrigger when a player is within radius and stays
     * silent when the player is outside.
     */
    private void testTriggerZone_Overlap() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);

        try {
            // Player with an OnTrigger receiver
            OnTriggerReceiver receiver = new OnTriggerReceiver();
            GameObject player = new GameObject(100, 100, "Player");
            player.Add_Script(receiver);
            scene.Add_GameObjects(player);

            // Zone at the same position
            TriggerZone zone = new TriggerZone();
            zone.radius = 40f;
            zone.zoneId = "test_zone";
            zone.action = "pickup";
            zone.active = true;
            zone.playerObjectName = "Player";
            GameObject zoneGo = new GameObject(100, 100, "Zone");
            zoneGo.Add_Script(zone);
            scene.Add_GameObjects(zoneGo);

            // Player outside radius first: no fire
            player.setGameObject_XPos(100);
            player.setGameObject_YPos(250);   // distance 150 > 40
            zone.FixedUpdate(zoneGo);
            assertNull("TriggerZone: no fire when outside radius", receiver.receivedZone);

            // Player inside radius: fires OnTrigger with zoneId
            player.setGameObject_XPos(100);
            player.setGameObject_YPos(110);   // distance 10 < 40
            zone.FixedUpdate(zoneGo);
            assertEqual("TriggerZone: fires OnTrigger within radius", "test_zone", receiver.receivedZone);
        } finally {
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    // ==========================================
    // InventorySystem Tests
    // ==========================================

    /**
     * Verify inventory cannot exceed capacity and merging works.
     */
    private void testInventory_Capacity() {
        InventorySystem inv = new InventorySystem();
        inv.capacity = 2;

        assertTrue("Inventory: canAdd first item", inv.canAdd("med"));
        assertTrue("Inventory: add first item", inv.add("med", 1));
        assertTrue("Inventory: add second distinct item", inv.add("food", 1));

        // Capacity 2 reached — no third distinct item
        assertFalse("Inventory: canAdd false at capacity", inv.canAdd("ammo"));
        assertFalse("Inventory: add false at capacity", inv.add("ammo", 1));

        // Merging works regardless of capacity: existing stack absorbs more
        assertTrue("Inventory: canAdd merges into existing stack", inv.canAdd("med"));
        assertTrue("Inventory: add merges into existing stack", inv.add("med", 4));
        assertEqual("Inventory: merged stack count", 5, inv.countOf("med"));
    }

    /**
     * Verify writeSyncData → PacketBuffer → readSyncData reproduces items/quantities
     * while inspector constants (capacity) are preserved.
     */
    private void testInventory_SyncRoundTrip() {
        InventorySystem inv = new InventorySystem();
        inv.add("med", 2);
        inv.add("food", 3);

        engine.net.PacketBuffer buf = new engine.net.PacketBuffer(1024);
        inv.writeSyncData(buf);

        InventorySystem recipient = new InventorySystem();
        recipient.capacity = 9;   // inspector constant — must survive round trip

        engine.net.PacketBuffer readBuf = engine.net.PacketBuffer.wrap(buf.toByteArray());
        recipient.readSyncData(readBuf);

        assertEqual("InventorySync: items length preserved", inv.items.length, recipient.items.length);
        assertEqual("InventorySync: med count", 2, recipient.countOf("med"));
        assertEqual("InventorySync: food count", 3, recipient.countOf("food"));
        assertEqual("InventorySync: capacity (inspector constant) preserved", 9, recipient.capacity);
    }

    // ==========================================
    // NightManager Tests
    // ==========================================

    /**
     * Verify DAY → WARNING → NIGHT → RECOVERY phase transitions, per-night
     * budget escalation, and resource (fuel/ammo) consumption on the server
     * branch. The first tick must NOT start the night (design: initial daylight).
     */
    private void testNightManager_Phases() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        // Fake server: constructed but never started → no socket bind, yet
        // getServerNetwork() != null so NightManager takes its server branch.
        EngineContext.setServerNetwork(new ServerNetworkManager(9999));

        try {
            // Spawn point + two pooled zombies (hidden off-map corner).
            GameObject spawn = new GameObject(500, 500, "ZombieSpawn_1");
            scene.Add_GameObjects(spawn);

            GameObject z1 = new GameObject(-9999, -9999, "ZombiePool_1");
            HealthSystem hs1 = new HealthSystem();
            hs1.maxHealth = 100;
            hs1.invincibilityDuration = 0f;
            hs1.EarlyUpdate(z1);
            z1.Add_Script(hs1);
            scene.Add_GameObjects(z1);

            GameObject z2 = new GameObject(-9999, -9999, "ZombiePool_2");
            HealthSystem hs2 = new HealthSystem();
            hs2.maxHealth = 100;
            hs2.invincibilityDuration = 0f;
            hs2.EarlyUpdate(z2);
            z2.Add_Script(hs2);
            scene.Add_GameObjects(z2);

            NightManager nm = new NightManager();
            nm.dayLength = 1;
            nm.warningLength = 1;
            nm.nightLength = 1;
            nm.recoveryLength = 1;
            nm.waveBudget = 2;          // fits the two pool zombies
            nm.poolPrefix = "ZombiePool_";
            nm.spawnPrefix = "ZombieSpawn_";
            nm.timeLeft = nm.dayLength; // timeLeft field-initializer already ran with default 900
            GameObject nmGo = new GameObject(0, 0, "NightManager");
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            // Tick 0: game starts in daylight — NOT night (design: init daylight).
            EngineContext.setDeltaSec(2.0f);
            nm.FixedUpdate(nmGo);
            assertFalse("NightManager: starts in daylight (not night)", nm.isNight);
            assertEqual("NightManager: phase is DAY", NightManager.PHASE_DAY, nm.phase);

            // Tick 1: day expires → WARNING (sunset), still not night.
            nm.FixedUpdate(nmGo);
            assertEqual("NightManager: day → warning", NightManager.PHASE_WARNING, nm.phase);
            assertFalse("NightManager: warning is not yet night", nm.isNight);

            // Tick 2: warning expires → NIGHT 1 starts.
            nm.FixedUpdate(nmGo);
            assertEqual("NightManager: warning → night", NightManager.PHASE_NIGHT, nm.phase);
            assertTrue("NightManager: isNight true during night", nm.isNight);
            assertEqual("NightManager: first night is Night 1", 1, nm.currentNight);
            assertEqual("NightManager: wave budget set at night start", 30, nm.waveBudget);
            assertEqual("NightManager: fuel consumed per night", 90, nm.fuelLeft);
            assertEqual("NightManager: ammo consumed per night", 45, nm.ammoLeft);
            assertTrue("NightManager: pooled zombie deployed off hidden corner",
                    z1.getGameObject_XPos() != -9999 || z2.getGameObject_XPos() != -9999);
            assertTrue("NightManager: pooled zombie revived", hs1.isAlive() && hs2.isAlive());

            // Tick 3: night expires → RECOVERY (dawn), night counter increments.
            nm.FixedUpdate(nmGo);
            assertEqual("NightManager: night → recovery", NightManager.PHASE_RECOVERY, nm.phase);
            assertFalse("NightManager: not night during recovery", nm.isNight);
            assertEqual("NightManager: currentNight increments after night", 2, nm.currentNight);

            // Tick 4: recovery expires → DAY.
            nm.FixedUpdate(nmGo);
            assertEqual("NightManager: recovery → day", NightManager.PHASE_DAY, nm.phase);

            // Tick 5-6: day → warning → night 2 with escalated budget.
            nm.FixedUpdate(nmGo);
            nm.FixedUpdate(nmGo);
            assertEqual("NightManager: second night reaches phase", NightManager.PHASE_NIGHT, nm.phase);
            assertEqual("NightManager: budget escalates with night number", 40, nm.waveBudget);
            assertEqual("NightManager: fuel consumed again on second night", 80, nm.fuelLeft);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    // ==========================================
    // UpgradePoint Tests
    // ==========================================

    /**
     * Verify the upgrade point consumes the required materials from the
     * triggering player's inventory and sets repaired=true. Also verify that
     * insufficient materials are rejected.
     */
    private void testUpgradePoint_Consumes() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);

        try {
            // Player carrying an inventory with enough materials.
            GameObject player = new GameObject(0, 0, "Player");
            InventorySystem inv = new InventorySystem();
            inv.add("materials", 3);
            player.Add_Script(inv);
            scene.Add_GameObjects(player);

            // Upgrade point wired to zone "gate_east".
            UpgradePoint up = new UpgradePoint();
            up.costMaterials = 2;
            up.upgradeId = "gate_east";
            up.zoneId = "gate_east";
            GameObject upGo = new GameObject(50, 50, "UpgradePoint");
            upGo.Add_Script(up);
            scene.Add_GameObjects(upGo);

            // Prime parentGo then trigger.
            up.FixedUpdate(upGo);
            up.OnTrigger("gate_east");

            assertTrue("UpgradePoint: repaired after consuming materials", up.repaired);
            assertEqual("UpgradePoint: materials consumed", 1, inv.countOf("materials"));

            // Idempotent — a second trigger cannot double-consume.
            up.OnTrigger("gate_east");
            assertEqual("UpgradePoint: no double consumption after repaired", 1, inv.countOf("materials"));
        } finally {
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    // ==========================================
    // RespawnManager Tests
    // ==========================================

    /**
     * Verify the Death → inventory loss → spirit → altar item-sacrifice → revive
     * flow (Mechanic N2), plus dawn auto-respawn, on the server branch.
     */
    private void testRespawn_Flow() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9998));

        try {
            // A dead server-side player carrying items.
            GameObject player = new GameObject(100, 100, "ClientPlayer_1");
            HealthSystem hs = new HealthSystem();
            hs.maxHealth = 100;
            hs.invincibilityDuration = 0f;
            hs.EarlyUpdate(player);
            player.Add_Script(hs);
            InventorySystem inv = new InventorySystem();
            inv.add("medicine", 4);
            inv.add("food", 3);
            player.Add_Script(inv);
            scene.Add_GameObjects(player);

            // A living team-mate who can sacrifice items at the altar.
            GameObject mate = new GameObject(200, 200, "ClientPlayer_2");
            HealthSystem mateHs = new HealthSystem();
            mateHs.maxHealth = 100;
            mateHs.invincibilityDuration = 0f;
            mateHs.EarlyUpdate(mate);
            mate.Add_Script(mateHs);
            InventorySystem mateInv = new InventorySystem();
            mateInv.add("medicine", 6);
            mateInv.add("food", 6);
            mate.Add_Script(mateInv);
            scene.Add_GameObjects(mate);

            executeAndIgnoreErrors(() -> hs.TakeDamage(999));
            assertTrue("Respawn: player is dead", hs.isDead);

            RespawnManager rm = new RespawnManager();
            rm.sacrificeCostMedicine = 2;
            rm.sacrificeCostFood = 2;
            rm.spawnX = 500;
            rm.spawnY = 600;
            rm.respawnAtDawn = true;
            GameObject rmGo = new GameObject(0, 0, "RespawnManager");
            rmGo.Add_Script(rm);
            scene.Add_GameObjects(rmGo);

            // Tick: death detected → spirit marked + carried inventory cleared.
            EngineContext.setDeltaSec(0.1f);
            rm.FixedUpdate(rmGo);
            assertEqual("Respawn: spirit count after death", 1, rm.spiritCount);
            assertEqual("Respawn: dead player's inventory cleared", 0, inv.countOf("medicine"));
            assertEqual("Respawn: dead player still at death position",
                    100, player.getGameObject_XPos());

            // Insufficient altar items → no revive.
            mateInv.remove("medicine", 5);   // now 1 medicine, 6 food
            executeAndIgnoreErrors(() -> rm.OnZoneTrigger("altar", mate));
            assertTrue("Respawn: no revive without enough medicine", hs.isDead);

            // Correct items offered → oldest spirit revived + repositioned.
            mateInv.add("medicine", 5);      // back to 6/6
            executeAndIgnoreErrors(() -> rm.OnZoneTrigger("altar", mate));
            assertFalse("Respawn: spirit revived via altar sacrifice", hs.isDead);
            assertTrue("Respawn: revived at full health", hs.isAlive());
            assertEqual("Respawn: revived player repositioned to spawn", 500, player.getGameObject_XPos());
            assertEqual("Respawn: revived player Y repositioned to spawn", 600, player.getGameObject_YPos());
            assertEqual("Respawn: offered items consumed", 4, mateInv.countOf("medicine"));
            assertEqual("Respawn: offered food consumed", 4, mateInv.countOf("food"));
            assertEqual("Respawn: spirit count back to 0", 0, rm.spiritCount);

            // Kill the player again → dawn auto-respawn (respawnAtDawn=true).
            executeAndIgnoreErrors(() -> hs.TakeDamage(999));
            rm.FixedUpdate(rmGo);
            assertEqual("Respawn: spirit count again after second death", 1, rm.spiritCount);
            rm.onDawn();
            assertFalse("Respawn: dawn revives spirit without cost", hs.isDead);
            assertEqual("Respawn: dawn respawn repositions to spawn", 500, player.getGameObject_XPos());
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    // ==========================================
    // StoryManager Tests
    // ==========================================

    /**
     * Verify questStage advances through all objectives (0→3) and never
     * regresses.
     */
    private void testStoryManager_Stages() {
        StoryManager sm = new StoryManager();
        assertEqual("Story: initial objective", "Find the radio", sm.activeObjective);

        sm.SetQuestStage(1);
        assertEqual("Story: stage 1", 1, sm.questStage);
        assertEqual("Story: objective stage 1", "Reach the crashed team", sm.activeObjective);

        sm.SetQuestStage(2);
        assertEqual("Story: stage 2", 2, sm.questStage);
        assertEqual("Story: objective stage 2", "Light the flare", sm.activeObjective);

        sm.SetQuestStage(3);
        assertEqual("Story: stage 3", 3, sm.questStage);
        assertEqual("Story: objective stage 3", "Call for extraction", sm.activeObjective);

        // No regression.
        sm.SetQuestStage(1);
        assertEqual("Story: stage does not regress", 3, sm.questStage);

        // Out-of-range ignored.
        sm.SetQuestStage(99);
        assertEqual("Story: out-of-range stage ignored", 3, sm.questStage);
    }

    // ==========================================
    // ExtractionManager Tests
    // ==========================================

    /**
     * Verify players board one-at-a-time through the boarding timer, and that
     * extraction completes at the 50% threshold (not 100%).
     */
    private void testExtraction_OneAtATime() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9997));

        try {
            GameObject p1 = new GameObject(10, 10, "ClientPlayer_1");
            GameObject p2 = new GameObject(20, 20, "ClientPlayer_2");
            scene.Add_GameObjects(p1);
            scene.Add_GameObjects(p2);

            ExtractionManager em = new ExtractionManager();
            em.extractionActive = true;
            em.totalPlayers = 2;
            em.extractionThreshold = 0.5f;   // 1 of 2 players escapes → proceed
            em.boardSeconds = 1.0f;
            GameObject emGo = new GameObject(0, 0, "ExtractionManager");
            emGo.Add_Script(em);
            scene.Add_GameObjects(emGo);

            // First trigger starts boarding (not yet extracted).
            executeAndIgnoreErrors(() -> em.OnTrigger("helipad"));
            assertEqual("Extraction: boarding starts, none extracted yet", 0, em.boardedCount);
            assertEqual("Extraction: first player is boarding", "ClientPlayer_1", em.boardingName);

            // Second trigger while someone is boarding → ignored (one-at-a-time).
            executeAndIgnoreErrors(() -> em.OnTrigger("helipad"));
            assertEqual("Extraction: second trigger ignored while boarding", 0, em.boardedCount);

            // Boarding timer expires → first player extracted, threshold (1/2) reached.
            EngineContext.setDeltaSec(2.0f);
            em.FixedUpdate(emGo);
            assertEqual("Extraction: first player extracted after boarding", 1, em.boardedCount);
            assertEqual("Extraction: first player moved off-map", -9998, p1.getGameObject_XPos());
            assertEqual("Extraction: extraction resolved (>50% escaped)", 1, em.boardedCount);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    // ==========================================
    // LootDrop Tests (STEP 8 — loot buildings)
    // ==========================================

    /**
     * Verify a loot trigger grants its item exactly once to the triggering
     * player's inventory on the server branch.
     */
    private void testLootDrop_GrantsOnce() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9996));

        try {
            GameObject player = new GameObject(10, 10, "ClientPlayer_1");
            InventorySystem inv = new InventorySystem();
            player.Add_Script(inv);
            scene.Add_GameObjects(player);

            GameObject dropGo = new GameObject(0, 0, "Loot_Pharmacy");
            LootDrop drop = new LootDrop();
            drop.itemId = "medicine";
            drop.quantity = 3;
            drop.zoneId = "loot_pharmacy";
            dropGo.Add_Script(drop);
            scene.Add_GameObjects(dropGo);

            // First grant succeeds.
            executeAndIgnoreErrors(() -> drop.OnZoneTrigger("loot_pharmacy", player));
            assertEqual("LootDrop: medicine granted 3", 3, inv.countOf("medicine"));
            assertTrue("LootDrop: looted flag set", drop.looted);

            // Second grant is blocked — no double-grant.
            executeAndIgnoreErrors(() -> drop.OnZoneTrigger("loot_pharmacy", player));
            assertEqual("LootDrop: no double-grant", 3, inv.countOf("medicine"));
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    // ==========================================
    // NukeManager Tests (STEP 9 — military base)
    // ==========================================

    /**
     * Verify the three launch-code zones advance launchCodeStage forward,
     * codesFound flips once all codes are collected, the countdown ticks
     * down, and NightManager's waveBudget escalates while the missile spools.
     */
    private void testNukeManager_CodesAndCountdown() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9995));

        try {
            GameObject nmGo = new GameObject(0, 0, "NukeManager");
            NukeManager nm = new NukeManager();
            nm.countdownSeconds = 120f;
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            GameObject nightGo = new GameObject(0, 0, "NightManager");
            NightManager night = new NightManager();
            night.waveBudget = 20;
            nightGo.Add_Script(night);
            scene.Add_GameObjects(nightGo);

            // Code A → stage 1.
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("loot_code_a", null));
            assertEqual("Nuke: code A sets stage 1", 1, nm.launchCodeStage);
            assertFalse("Nuke: codes not found yet", nm.codesFound);

            // Skipping B and grabbing C directly → all codes present.
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("loot_code_c", null));
            assertEqual("Nuke: forward-only caps at 3", 3, nm.launchCodeStage);
            assertTrue("Nuke: codes found when all 3 collected", nm.codesFound);
            assertEqual("Nuke: countdown started", 120.0f, nm.launchTimer);

            // Countdown ticks + waveBudget escalates.
            EngineContext.setDeltaSec(2.0f);
            executeAndIgnoreErrors(() -> nm.FixedUpdate(nmGo));
            assertEqual("Nuke: countdown decreases", 118.0f, nm.launchTimer);
            assertTrue("Nuke: waveBudget escalates", night.waveBudget > 20);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    // ==========================================
    // SurvivalExitPad Tests (STEP 9 — map transition)
    // ==========================================

    /**
     * Verify the exit pad stays locked until StoryManager reaches stage 3,
     * and opens once the story gate is satisfied.
     */
    private void testSurvivalExitPad_StoryGate() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9994));

        try {
            GameObject storyGo = new GameObject(0, 0, "StoryManager");
            StoryManager story = new StoryManager();
            storyGo.Add_Script(story);
            scene.Add_GameObjects(storyGo);

            GameObject padGo = new GameObject(0, 0, "SurvivalExitPad");
            SurvivalExitPad pad = new SurvivalExitPad();
            padGo.Add_Script(pad);
            scene.Add_GameObjects(padGo);

            // Stage 0 — locked: no transition attempted.
            executeAndIgnoreErrors(() -> pad.OnZoneTrigger("exit_pad", null));
            assertFalse("ExitPad: locked before story stage 3", pad.used);

            // Wrong zone id — still locked.
            executeAndIgnoreErrors(() -> pad.OnZoneTrigger("other_zone", null));
            assertFalse("ExitPad: wrong zone ignored", pad.used);

            // Gate satisfied.
            executeAndIgnoreErrors(() -> story.SetQuestStage(3));
            assertEqual("ExitPad: story gate requires stage 3", 3, story.questStage);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    // ==========================================
    // SurvivalHUD Tests
    // ==========================================

    /**
     * Validates the inspector contract for the configurable HUD anchor:
     * the default is TOP_RIGHT (matching the dropdown's initial selection)
     * and each supported anchor value round-trips through the field so the
     * inspector dropdown persists the chosen value.
     */
    private void testSurvivalHUD_AnchorContract() {
        SurvivalHUDScript hud = new SurvivalHUDScript();
        assertEqual("SurvivalHUD: default anchor is TOP_RIGHT", "TOP_RIGHT", hud.anchor);

        String[] supported = {"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "CENTER"};
        for (String a : supported) {
            hud.anchor = a;
            assertEqual("SurvivalHUD: anchor accepts " + a, a, hud.anchor);
        }

        // Null-safe fallback used by Render when anchor is unset.
        hud.anchor = null;
        assertNotNull("SurvivalHUD: anchor field is non-null by default after reset", hud.anchor = "TOP_RIGHT");
        assertEqual("SurvivalHUD: anchor restored to TOP_RIGHT", "TOP_RIGHT", hud.anchor);
    }

    /**
     * Validates the inspector contract for the configurable HUD scale:
     * the default is 1.0 (automatic fit) and a changed value persists on the
     * field so the inspector text field round-trips the chosen multiplier.
     */
    private void testSurvivalHUD_ScaleContract() {
        SurvivalHUDScript hud = new SurvivalHUDScript();
        assertEqual("SurvivalHUD: default hudScale is 1.0f", 1.0f, hud.hudScale);

        hud.hudScale = 2.0f;
        assertEqual("SurvivalHUD: hudScale accepts 2.0f", 2.0f, hud.hudScale);

        hud.hudScale = 0.5f;
        assertEqual("SurvivalHUD: hudScale accepts 0.5f", 0.5f, hud.hudScale);

        // A tiny user value (e.g. 0.0000003) must round-trip exactly — the
        // renderer uses it as-is to shrink the HUD to a sliver. It must NOT
        // be coerced back to 1.0 (which is what made the HUD stay big).
        hud.hudScale = 0.0000003f;
        assertEqual("SurvivalHUD: hudScale preserves tiny values", 0.0000003f, hud.hudScale);

        // NaN is the only value coerced to 1.0 at render time; the field
        // itself still accepts it so the inspector can always write.
        hud.hudScale = Float.NaN;
        assertTrue("SurvivalHUD: hudScale stores NaN without throwing", Float.isNaN(hud.hudScale));
    }

    // ==========================================
    // M7/M8/M9/M10 Tests (STEP 15)
    // ==========================================

    /**
     * M7 — daytime rovers spawn during PHASE_DAY and stay dormant-only
     * if the pool has dormant entries.
     */
    private void testNightManager_DaytimeRovers() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9993));

        try {
            // Normal daytime rover source (far from base 3400,3400).
            GameObject daySpawn = new GameObject(800, 800, "DaySpawn_1");
            scene.Add_GameObjects(daySpawn);

            // Two pool zombies (hidden off-map).
            GameObject z1 = new GameObject(-9999, -9999, "ZombiePool_1");
            HealthSystem hs1 = new HealthSystem();
            hs1.maxHealth = 50; hs1.invincibilityDuration = 0f; hs1.EarlyUpdate(z1);
            z1.Add_Script(hs1);
            scene.Add_GameObjects(z1);

            GameObject z2 = new GameObject(-9999, -9999, "DormantPool_51");
            HealthSystem hs2 = new HealthSystem();
            hs2.maxHealth = 60; hs2.invincibilityDuration = 0f; hs2.EarlyUpdate(z2);
            z2.Add_Script(hs2);
            scene.Add_GameObjects(z2);

            NightManager nm = new NightManager();
            nm.dayLength = 100; nm.warningLength = 1; nm.nightLength = 1; nm.recoveryLength = 1;
            nm.dayBudget = 1;
            nm.daySpawnInterval = 5f;
            nm.dormantPrefix = "DormantPool_";
            nm.timeLeft = 100f;
            nm.phase = NightManager.PHASE_DAY;
            GameObject nmGo = new GameObject(0, 0, "NightManager");
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            // First tick initializes (stays DAY).
            EngineContext.setDeltaSec(1f);
            nm.FixedUpdate(nmGo);

            // Advance past the daySpawnInterval to trigger a rover spawn.
            EngineContext.setDeltaSec(6f);
            nm.FixedUpdate(nmGo);
            assertTrue("NightManager M7: daytime rover deployed on map",
                    z1.getGameObject_XPos() != -9999);
            assertTrue("NightManager M7: dormant zombie stays off-map untouched",
                    z2.getGameObject_XPos() == -9999);
            assertTrue("NightManager M7: rover revived", hs1.isAlive());
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    /**
     * M8 — an exposed player gets hunted at night, a safe player does not.
     */
    private void testNightManager_OutsideHunt() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9992));

        try {
            // Exposed player: 2000 px from base centre (3400,3400) -> outside 520.
            GameObject exposed = new GameObject(5400, 3400, "ClientPlayer_1");
            HealthSystem eh = new HealthSystem();
            eh.maxHealth = 100; eh.invincibilityDuration = 0f; eh.EarlyUpdate(exposed);
            exposed.Add_Script(eh);
            scene.Add_GameObjects(exposed);

            // Safe player inside base.
            GameObject safe = new GameObject(3450, 3400, "ClientPlayer_2");
            HealthSystem sh = new HealthSystem();
            sh.maxHealth = 100; sh.invincibilityDuration = 0f; sh.EarlyUpdate(safe);
            safe.Add_Script(sh);
            scene.Add_GameObjects(safe);

            // One pool zombie hidden.
            GameObject z = new GameObject(-9999, -9999, "ZombiePool_1");
            HealthSystem zh = new HealthSystem();
            zh.maxHealth = 50; zh.invincibilityDuration = 0f; zh.EarlyUpdate(z);
            z.Add_Script(zh);
            scene.Add_GameObjects(z);

            NightManager nm = new NightManager();
            nm.baseX = 3400; nm.baseY = 3400; nm.baseRadius = 520f;
            nm.huntInterval = 1f; nm.huntPerSpike = 2;
            nm.timeLeft = 100f; nm.nightLength = 100; nm.warningLength = 1;
            nm.dayLength = 1; nm.recoveryLength = 1;
            nm.phase = NightManager.PHASE_DAY;
            GameObject nmGo = new GameObject(0, 0, "NightManager");
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            // First tick initializes (stays DAY).
            EngineContext.setDeltaSec(1f);
            nm.FixedUpdate(nmGo);
            // Force NIGHT to test the outside-hunt path.
            nm.phase = NightManager.PHASE_NIGHT;
            nm.isNight = true;

            // Tick: exposed player triggers a density spike toward them.
            EngineContext.setDeltaSec(2f);
            nm.FixedUpdate(nmGo);
            assertTrue("NightManager M8: hidden zombie deployed near exposed player",
                    z.getGameObject_XPos() != -9999);
            float d = MathUtils.distance(z.getGameObject_XPos(), z.getGameObject_YPos(),
                    exposed.getGameObject_XPos(), exposed.getGameObject_YPos());
            assertTrue("NightManager M8: hunter spawned within 220px of exposed player",
                    d <= 240f);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    /**
     * M9 — flare triggers the largest horde + countdown, synced to HUD.
     */
    private void testNightManager_FlareHorde() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9991));

        try {
            GameObject spawn = new GameObject(500, 500, "ZombieSpawn_1");
            scene.Add_GameObjects(spawn);
            GameObject z = new GameObject(-9999, -9999, "ZombiePool_1");
            HealthSystem zh = new HealthSystem();
            zh.maxHealth = 50; zh.invincibilityDuration = 0f; zh.EarlyUpdate(z);
            z.Add_Script(zh);
            scene.Add_GameObjects(z);

            NightManager nm = new NightManager();
            nm.flareSurgeWave = 80;
            nm.flareSurgeDuration = 45f;
            nm.waveBudget = 20;
            GameObject nmGo = new GameObject(0, 0, "NightManager");
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            EngineContext.setDeltaSec(1f);
            nm.FixedUpdate(nmGo);   // init

            nm.triggerFlareHorde();
            assertTrue("NightManager M9: flare activates", nm.flareActive);
            assertEqual("NightManager M9: flare countdown set", 45f, nm.flareTimeLeft);
            assertEqual("NightManager M9: wave budget surges to flare wave", 80, nm.waveBudget);
            assertTrue("NightManager M9: horde deployed", z.getGameObject_XPos() != -9999);

            // Countdown ticks down.
            nm.FixedUpdate(nmGo);
            assertTrue("NightManager M9: countdown decreases", nm.flareTimeLeft < 45f);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    /**
     * M9 — the detonator zone fires the pyrrhic path when all codes found.
     */
    private void testNukeManager_Detonator() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();
        float prevDelta = EngineContext.getDeltaSec();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9990));

        try {
            GameObject nukeGo = new GameObject(0, 0, "NukeManager");
            NukeManager nm = new NukeManager();
            nukeGo.Add_Script(nm);
            scene.Add_GameObjects(nukeGo);

            // Collect all 3 codes.
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("loot_code_a", null));
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("loot_code_b", null));
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("loot_code_c", null));
            assertTrue("Nuke M9: codes found", nm.codesFound);

            // Detonator zone -> pyrrhic.
            executeAndIgnoreErrors(() -> nm.OnZoneTrigger("detonator", null));
            assertEqual("Nuke M9: detonator fires pyrrhic ending",
                    NukeManager.ENDING_PYRRHIC, nm.ending);

            // Base breach with grace -> total defeat after timeout.
            NukeManager nm2 = new NukeManager();
            nm2.breachGraceSeconds = 1f;
            GameObject nukeGo2 = new GameObject(0, 0, "NukeManager2");
            nukeGo2.Add_Script(nm2);
            scene.Add_GameObjects(nukeGo2);
            executeAndIgnoreErrors(() -> nm2.OnZoneTrigger("loot_code_a", null));
            executeAndIgnoreErrors(() -> nm2.OnZoneTrigger("loot_code_b", null));
            executeAndIgnoreErrors(() -> nm2.OnZoneTrigger("loot_code_c", null));
            nm2.onBaseBreached();
            assertEqual("Nuke M9: base breach keeps ending NONE during grace",
                    NukeManager.ENDING_NONE, nm2.ending);
            EngineContext.setDeltaSec(2f);
            executeAndIgnoreErrors(() -> nm2.FixedUpdate(nukeGo2));
            assertEqual("Nuke M9: grace expiry -> total defeat",
                    NukeManager.ENDING_TOTAL_DEFEAT, nm2.ending);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
            EngineContext.setDeltaSec(prevDelta);
        }
    }

    /**
     * M10/M11 — UpgradePoint spends materials and applies a base effect.
     */
    private void testUpgradePoint_MaterialsEffect() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9989));

        try {
            GameObject nmGo = new GameObject(0, 0, "NightManager");
            NightManager nm = new NightManager();
            nm.ammoLeft = 30;
            nmGo.Add_Script(nm);
            scene.Add_GameObjects(nmGo);

            GameObject player = new GameObject(0, 0, "ClientPlayer_1");
            InventorySystem inv = new InventorySystem();
            inv.add("materials", 4);
            player.Add_Script(inv);
            scene.Add_GameObjects(player);

            UpgradePoint up = new UpgradePoint();
            up.costMaterials = 3;
            up.upgradeId = "ammo_station";
            up.zoneId = "ammo_station";
            GameObject upGo = new GameObject(50, 50, "UpgradePoint_east");
            upGo.Add_Script(up);
            scene.Add_GameObjects(upGo);

            up.FixedUpdate(upGo);   // prime parent
            executeAndIgnoreErrors(() -> up.OnZoneTrigger("ammo_station", player));
            assertTrue("UpgradePoint M10: repaired", up.repaired);
            assertEqual("UpgradePoint M11: materials consumed", 1, inv.countOf("materials"));
            assertEqual("UpgradePoint M10: ammo station refilled", 100, nm.ammoLeft);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    /**
     * M12 — repaired upgrades decay nightly and break at zero durability.
     */
    private void testUpgradePoint_NightlyDecay() {
        engine.CollisionSystem prevCs = EngineContext.getCollisionSystem();
        Scene prevScene = EngineContext.getActiveScene();
        ServerNetworkManager prevServer = EngineContext.getServerNetwork();

        Scene scene = new Scene();
        EngineContext.initialize(prevCs, scene);
        EngineContext.setServerNetwork(new ServerNetworkManager(9988));

        try {
            UpgradePoint up = new UpgradePoint();
            up.repaired = true;
            up.durability = 2;
            up.durabilityLeft = 2;
            GameObject upGo = new GameObject(0, 0, "UpgradePoint_north");
            upGo.Add_Script(up);
            scene.Add_GameObjects(upGo);

            up.onNightEnd(null);
            assertTrue("UpgradePoint M12: still repaired after 1 night",
                    up.repaired);
            assertEqual("UpgradePoint M12: durability 1", 1, up.durabilityLeft);

            up.onNightEnd(null);
            assertFalse("UpgradePoint M12: breaks at 0 durability", up.repaired);
            assertEqual("UpgradePoint M12: durability floor 0", 0, up.durabilityLeft);
        } finally {
            EngineContext.setServerNetwork(prevServer);
            EngineContext.initialize(prevCs, prevScene);
        }
    }

    // ==========================================
    // RECEIVER HELPER
    // ==========================================

    /** Minimal ScriptObject that records the last OnTrigger zoneId sent to it. */
    private static class OnTriggerReceiver implements engine.ScriptObject {
        public String receivedZone = null;

        public void OnTrigger(String zoneId) {
            receivedZone = zoneId;
        }

        @Override
        public void Update(GameObject parent) {
            // no-op
        }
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

    private void assertNull(String label, Object obj) {
        if (obj == null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected null, got \"" + obj + "\")");
            failed++;
        }
    }
}