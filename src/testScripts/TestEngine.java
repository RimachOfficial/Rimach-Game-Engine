package testScripts;

import engine.MathUtils;
import engine.math.BoundingBox;
import engine.ObjectPool;
import engine.ScreenShake;
import engine.TilemapData;
import engine.TilemapLayeredData;
import engine.ParticleEmitter;
import engine.ParticleEmitter.ParticleConfig;
import engine.GameObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@code src/engine/} classes (BoundingBox, MathUtils,
 * ObjectPool, ScreenShake, TilemapData, TilemapLayeredData).
 * <p>
 * Tests geometry, interpolation, object pooling, screen shake state management,
 * and tilemap data validation.
 * </p>
 */
public class TestEngine {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestEngine ===");

        // BoundingBox
        testBoundingBox_Constructor();
        testBoundingBox_Overlaps();
        testBoundingBox_OverlapsNull();
        testBoundingBox_ContainsPoint();
        testBoundingBox_GetRightBottom();
        testBoundingBox_MovedBy();

        // MathUtils
        testMathUtils_Lerp();
        testMathUtils_Clamp();
        testMathUtils_Clamp01();
        testMathUtils_Distance();
        testMathUtils_DistanceGameObject();
        testMathUtils_DistanceNull();
        testMathUtils_Remap();
        testMathUtils_RandomRange();

        // ObjectPool
        testObjectPool_RequestReturnsActive();
        testObjectPool_ReturnAndReuse();
        testObjectPool_AvailableCount();
        testObjectPool_Clear();
        testObjectPool_ReturnNull();

        // ScreenShake
        testScreenShake_InitialState();
        testScreenShake_ShakeAndStop();
        testScreenShake_UpdateDecay();

        // TilemapData
        testTilemapData_Valid();
        testTilemapData_InvalidDimensions();
        testTilemapData_InvalidTileSize();
        testTilemapData_NullGrids();

        // TilemapLayeredData
        testTilemapLayeredData_Valid();
        testTilemapLayeredData_Invalid();
        testTilemapLayeredData_NullLayers();
        testTilemapLayeredData_EmptyLayers();
        testTilemapLayeredData_LayerBadGrid();

        // ParticleEmitter
        testParticleEmitter_InitialState();
        testParticleEmitter_Clear();
        testParticleEmitter_UpdateRemovesDead();
        testParticleEmitter_EmitBurst();
        testParticleEmitter_EmitDirectional();
        testParticleEmitter_Emit();
        testParticleEmitter_GlobalGravity();
        testParticleEmitter_ConfigDefaults();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() { return results; }

    // ==========================================
    // BoundingBox Tests
    // ==========================================

    private void testBoundingBox_Constructor() {
        BoundingBox box = new BoundingBox(10f, 20f, 100f, 50f);
        assertEqual("BoundingBox: constructor x", 10f, box.x);
        assertEqual("BoundingBox: constructor y", 20f, box.y);
        assertEqual("BoundingBox: constructor width", 100f, box.width);
        assertEqual("BoundingBox: constructor height", 50f, box.height);
    }

    private void testBoundingBox_Overlaps() {
        BoundingBox a = new BoundingBox(0, 0, 50, 50);
        BoundingBox b = new BoundingBox(25, 25, 50, 50);
        assertTrue("BoundingBox: overlapping boxes", a.overlaps(b));

        BoundingBox c = new BoundingBox(100, 100, 50, 50);
        assertFalse("BoundingBox: non-overlapping boxes", a.overlaps(c));

        // Touching edges count as overlap (x < other.x + w is strict)
        BoundingBox d = new BoundingBox(50, 0, 50, 50);
        // a.right=50, d.x=50 → a.x(0) < d.x(50)+d.w(50) → true
        // a.x(0)+a.w(50)=50 > d.x(50)=50 → false (strict >)
        // So touching edge returns false for strict comparison
        assertFalse("BoundingBox: edge-touching boxes", a.overlaps(d));
    }

    private void testBoundingBox_OverlapsNull() {
        BoundingBox a = new BoundingBox(0, 0, 50, 50);
        assertFalse("BoundingBox: overlaps null returns false", a.overlaps(null));
    }

    private void testBoundingBox_ContainsPoint() {
        BoundingBox box = new BoundingBox(10, 10, 30, 30);
        assertTrue("BoundingBox: contains interior point", box.containsPoint(20, 20));
        assertTrue("BoundingBox: contains edge point", box.containsPoint(10, 10));
        assertTrue("BoundingBox: contains edge far point", box.containsPoint(40, 40));
        assertFalse("BoundingBox: outside point", box.containsPoint(5, 5));
        assertFalse("BoundingBox: outside far point", box.containsPoint(50, 50));
    }

    private void testBoundingBox_GetRightBottom() {
        BoundingBox box = new BoundingBox(15, 25, 80, 40);
        assertEqual("BoundingBox: getRight", 95f, box.getRight());
        assertEqual("BoundingBox: getBottom", 65f, box.getBottom());
    }

    private void testBoundingBox_MovedBy() {
        BoundingBox box = new BoundingBox(0, 0, 50, 50);
        BoundingBox moved = box.movedBy(10, 20);
        assertEqual("BoundingBox: movedBy x", 10f, moved.x);
        assertEqual("BoundingBox: movedBy y", 20f, moved.y);
        assertEqual("BoundingBox: movedBy width unchanged", 50f, moved.width);
        assertEqual("BoundingBox: movedBy height unchanged", 50f, moved.height);
        // Original unchanged
        assertEqual("BoundingBox: original x unchanged", 0f, box.x);
    }

    // ==========================================
    // MathUtils Tests
    // ==========================================

    private void testMathUtils_Lerp() {
        assertEqual("MathUtils: lerp t=0", 10f, MathUtils.lerp(10, 20, 0f));
        assertEqual("MathUtils: lerp t=1", 20f, MathUtils.lerp(10, 20, 1f));
        assertEqual("MathUtils: lerp t=0.5", 15f, MathUtils.lerp(10, 20, 0.5f));
        assertEqual("MathUtils: lerp clamped t<0", 10f, MathUtils.lerp(10, 20, -1f));
        assertEqual("MathUtils: lerp clamped t>1", 20f, MathUtils.lerp(10, 20, 2f));
    }

    private void testMathUtils_Clamp() {
        assertEqual("MathUtils: clamp mid", 5f, MathUtils.clamp(5, 0, 10));
        assertEqual("MathUtils: clamp below min", 0f, MathUtils.clamp(-5, 0, 10));
        assertEqual("MathUtils: clamp above max", 10f, MathUtils.clamp(15, 0, 10));
        assertEqual("MathUtils: clamp at min", 0f, MathUtils.clamp(0, 0, 10));
        assertEqual("MathUtils: clamp at max", 10f, MathUtils.clamp(10, 0, 10));
    }

    private void testMathUtils_Clamp01() {
        assertEqual("MathUtils: clamp01 mid", 0.5f, MathUtils.clamp01(0.5f));
        assertEqual("MathUtils: clamp01 below", 0f, MathUtils.clamp01(-1f));
        assertEqual("MathUtils: clamp01 above", 1f, MathUtils.clamp01(2f));
    }

    private void testMathUtils_Distance() {
        assertEqual("MathUtils: distance zero", 0f, MathUtils.distance(0, 0, 0, 0));
        assertEqual("MathUtils: distance X only", 10f, MathUtils.distance(0, 0, 10, 0));
        assertEqual("MathUtils: distance Y only", 5f, MathUtils.distance(0, 0, 0, 5));
        // 3-4-5 triangle
        assertEqual("MathUtils: distance 3-4-5", 5f, MathUtils.distance(0, 0, 3, 4));
    }

    private void testMathUtils_DistanceGameObject() {
        GameObject a = new GameObject(0, 0, "A");
        GameObject b = new GameObject(3, 4, "B");
        assertEqual("MathUtils: distance GameObject 3-4-5", 5f, MathUtils.distance(a, b));
    }

    private void testMathUtils_DistanceNull() {
        GameObject a = new GameObject(0, 0, "A");
        assertEqual("MathUtils: distance null a", 0f, MathUtils.distance(null, a));
        assertEqual("MathUtils: distance null b", 0f, MathUtils.distance(a, null));
        assertEqual("MathUtils: distance null both", 0f, MathUtils.distance(null, null));
    }

    private void testMathUtils_Remap() {
        // remap(0.5, 0, 1, 0, 100) = 50
        assertEqual("MathUtils: remap 0.5→50", 50f, MathUtils.remap(0.5f, 0f, 1f, 0f, 100f));
        // remap(25, 0, 50, 0, 10) = 5
        assertEqual("MathUtils: remap 25→5", 5f, MathUtils.remap(25f, 0f, 50f, 0f, 10f));
    }

    private void testMathUtils_RandomRange() {
        // Test that randomRangeInt returns values within [min, max]
        for (int i = 0; i < 100; i++) {
            int val = MathUtils.randomRangeInt(5, 10);
            assertTrue("MathUtils: randomRangeInt in [5,10]", val >= 5 && val <= 10);
        }
        // Test that randomRange returns values within [min, max]
        for (int i = 0; i < 100; i++) {
            float val = MathUtils.randomRange(2.5f, 7.5f);
            assertTrue("MathUtils: randomRange in [2.5,7.5]", val >= 2.5f && val <= 7.5f);
        }
    }

    // ==========================================
    // ObjectPool Tests
    // ==========================================

    private void testObjectPool_RequestReturnsActive() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0, 0, "Obj"), 5);
        assertEqual("ObjectPool: available after alloc", 5, pool.availableCount());

        GameObject obj = pool.request();
        assertNotNull("ObjectPool: request returns non-null", obj);
        assertTrue("ObjectPool: requested object is active", obj.isActive());
        assertEqual("ObjectPool: available after request", 4, pool.availableCount());
    }

    private void testObjectPool_ReturnAndReuse() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0, 0, "Obj"));
        // Request an object, return it, request again — should get same one
        GameObject first = pool.request();
        first.setGameObject_XPos(42);
        pool.returnObject(first);

        assertEqual("ObjectPool: available after return", 1, pool.availableCount());
        assertFalse("ObjectPool: returned object inactive", first.isActive());

        GameObject second = pool.request();
        assertEqual("ObjectPool: reused same object", 42, second.getGameObject_XPos());
    }

    private void testObjectPool_AvailableCount() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0, 0, "Obj"), 3);
        assertEqual("ObjectPool: initial available", 3, pool.availableCount());

        pool.request();
        assertEqual("ObjectPool: available after 1 request", 2, pool.availableCount());

        pool.request();
        pool.request();
        // Exhausted pool
        assertEqual("ObjectPool: available after 3 requests", 0, pool.availableCount());

        // Request from empty pool should create new
        GameObject obj = pool.request();
        assertNotNull("ObjectPool: request from empty creates new", obj);
        assertEqual("ObjectPool: available still 0", 0, pool.availableCount());
    }

    private void testObjectPool_Clear() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0, 0, "Obj"), 5);
        pool.clear();
        assertEqual("ObjectPool: available after clear", 0, pool.availableCount());
    }

    private void testObjectPool_ReturnNull() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0, 0, "Obj"));
        // Should not throw
        pool.returnObject(null);
        assertEqual("ObjectPool: return null doesn't change count", 0, pool.availableCount());
    }

    // ==========================================
    // ScreenShake Tests
    // ==========================================

    private void testScreenShake_InitialState() {
        ScreenShake.stop();
        assertFalse("ScreenShake: not shaking initially", ScreenShake.isShaking());
        assertEqual("ScreenShake: initial offsetX", 0f, ScreenShake.getOffsetX());
        assertEqual("ScreenShake: initial offsetY", 0f, ScreenShake.getOffsetY());
    }

    private void testScreenShake_ShakeAndStop() {
        ScreenShake.stop();
        ScreenShake.shake(5f, 1f);
        assertTrue("ScreenShake: is shaking after shake()", ScreenShake.isShaking());

        ScreenShake.stop();
        assertFalse("ScreenShake: not shaking after stop()", ScreenShake.isShaking());
        assertEqual("ScreenShake: offsetX zero after stop", 0f, ScreenShake.getOffsetX());
        assertEqual("ScreenShake: offsetY zero after stop", 0f, ScreenShake.getOffsetY());
    }

    private void testScreenShake_UpdateDecay() {
        ScreenShake.stop();
        ScreenShake.shake(10f, 0.5f);
        assertTrue("ScreenShake: active after shake", ScreenShake.isShaking());

        // Update with enough time to expire
        boolean stillShaking = ScreenShake.update(0.6f);
        assertFalse("ScreenShake: expired after full duration", stillShaking);
        assertFalse("ScreenShake: isShaking false after expiry", ScreenShake.isShaking());
        assertEqual("ScreenShake: offsetX zero after expiry", 0f, ScreenShake.getOffsetX());
        assertEqual("ScreenShake: offsetY zero after expiry", 0f, ScreenShake.getOffsetY());
    }

    // ==========================================
    // TilemapData Tests
    // ==========================================

    private void testTilemapData_Valid() {
        TilemapData td = new TilemapData();
        td.tileWidth = 32;
        td.tileHeight = 32;
        td.mapWidth = 10;
        td.mapHeight = 8;
        td.tiles = new int[10][8];
        td.collision = new boolean[10][8];
        assertTrue("TilemapData: valid data passes", td.isValid());
    }

    private void testTilemapData_InvalidDimensions() {
        TilemapData td = new TilemapData();
        td.tileWidth = 32;
        td.tileHeight = 32;
        td.mapWidth = -1;
        td.mapHeight = 8;
        td.tiles = new int[1][8];
        td.collision = new boolean[1][8];
        assertFalse("TilemapData: negative mapWidth invalid", td.isValid());
    }

    private void testTilemapData_InvalidTileSize() {
        TilemapData td = new TilemapData();
        td.tileWidth = 0;
        td.tileHeight = 32;
        td.mapWidth = 10;
        td.mapHeight = 8;
        td.tiles = new int[10][8];
        td.collision = new boolean[10][8];
        assertFalse("TilemapData: zero tileWidth invalid", td.isValid());
    }

    private void testTilemapData_NullGrids() {
        TilemapData td = new TilemapData();
        td.tileWidth = 32;
        td.tileHeight = 32;
        td.mapWidth = 5;
        td.mapHeight = 5;
        td.tiles = null;
        td.collision = new boolean[5][5];
        assertFalse("TilemapData: null tiles invalid", td.isValid());
    }

    // ==========================================
    // TilemapLayeredData Tests
    // ==========================================

    private void testTilemapLayeredData_Valid() {
        TilemapLayeredData tld = new TilemapLayeredData();
        tld.tileWidth = 32;
        tld.tileHeight = 32;
        tld.mapWidth = 10;
        tld.mapHeight = 8;

        TilemapLayeredData.Layer layer = new TilemapLayeredData.Layer();
        layer.name = "Ground";
        layer.tiles = new int[10][8];
        layer.tileSetTexturePath = "ground.png";
        layer.tileSetColumns = 4;
        layer.hasCollision = false;
        tld.layers = new ArrayList<>();
        tld.layers.add(layer);

        assertTrue("TilemapLayeredData: valid data passes", tld.isValid());
    }

    private void testTilemapLayeredData_Invalid() {
        TilemapLayeredData tld = new TilemapLayeredData();
        tld.tileWidth = -1; // invalid
        tld.tileHeight = 32;
        tld.mapWidth = 10;
        tld.mapHeight = 8;
        tld.layers = new ArrayList<>();
        tld.layers.add(new TilemapLayeredData.Layer());
        assertFalse("TilemapLayeredData: negative tileWidth invalid", tld.isValid());
    }

    private void testTilemapLayeredData_NullLayers() {
        TilemapLayeredData tld = new TilemapLayeredData();
        tld.tileWidth = 32;
        tld.tileHeight = 32;
        tld.mapWidth = 5;
        tld.mapHeight = 5;
        tld.layers = null;
        assertFalse("TilemapLayeredData: null layers invalid", tld.isValid());
    }

    private void testTilemapLayeredData_EmptyLayers() {
        TilemapLayeredData tld = new TilemapLayeredData();
        tld.tileWidth = 32;
        tld.tileHeight = 32;
        tld.mapWidth = 5;
        tld.mapHeight = 5;
        tld.layers = new ArrayList<>();
        assertFalse("TilemapLayeredData: empty layers invalid", tld.isValid());
    }

    private void testTilemapLayeredData_LayerBadGrid() {
        TilemapLayeredData tld = new TilemapLayeredData();
        tld.tileWidth = 32;
        tld.tileHeight = 32;
        tld.mapWidth = 10;
        tld.mapHeight = 8;

        TilemapLayeredData.Layer layer = new TilemapLayeredData.Layer();
        layer.name = "BadLayer";
        layer.tiles = new int[5][8]; // Only 5 cols, mapWidth says 10
        tld.layers = new ArrayList<>();
        tld.layers.add(layer);

        assertFalse("TilemapLayeredData: tiles smaller than mapWidth invalid", tld.isValid());
    }

    // ==========================================
    // ParticleEmitter Tests
    // ==========================================

    private void testParticleEmitter_InitialState() {
        ParticleEmitter.clear();
        assertEqual("ParticleEmitter: initial count", 0, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_Clear() {
        ParticleConfig cfg = new ParticleConfig();
        ParticleEmitter.emitBurst(cfg, 10, 0, 0);
        assertTrue("ParticleEmitter: particles after emitBurst", ParticleEmitter.getParticleCount() > 0);
        ParticleEmitter.clear();
        assertEqual("ParticleEmitter: count after clear", 0, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_UpdateRemovesDead() {
        ParticleEmitter.clear();
        ParticleConfig cfg = new ParticleConfig();
        cfg.lifetimeMin = 0f;
        cfg.lifetimeMax = 0.01f; // very short life
        cfg.speedMin = 0;
        cfg.speedMax = 0;
        ParticleEmitter.emitBurst(cfg, 5, 0, 0);
        assertEqual("ParticleEmitter: emit 5 particles", 5, ParticleEmitter.getParticleCount());
        // Update past lifetime
        ParticleEmitter.update(0.1f);
        assertEqual("ParticleEmitter: all dead after update", 0, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_EmitBurst() {
        ParticleEmitter.clear();
        ParticleConfig cfg = new ParticleConfig();
        cfg.speedMin = 50;
        cfg.speedMax = 100;
        cfg.lifetimeMin = 1f;
        cfg.lifetimeMax = 1f;
        ParticleEmitter.emitBurst(cfg, 15, 100f, 200f);
        assertEqual("ParticleEmitter: emitBurst count", 15, ParticleEmitter.getParticleCount());

        // After a small update, particles should have moved
        ParticleEmitter.update(0.016f); // ~1 frame
        // All 15 should still be alive (life=1s)
        assertEqual("ParticleEmitter: particles alive after 1 frame", 15, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_EmitDirectional() {
        ParticleEmitter.clear();
        ParticleConfig cfg = new ParticleConfig();
        cfg.speedMin = 100;
        cfg.speedMax = 100;
        cfg.lifetimeMin = 0.5f;
        cfg.lifetimeMax = 0.5f;
        // Emit rightward (+x direction, angle=0) with narrow spread
        ParticleEmitter.emitDirectional(cfg, 10, 0f, 0f, 0f, 0.1f);
        assertEqual("ParticleEmitter: emitDirectional count", 10, ParticleEmitter.getParticleCount());

        // All particles should have positive x velocity (moving right)
        ParticleEmitter.update(0.1f);
        // getParticleCount should still be 10 (life=0.5s)
        assertEqual("ParticleEmitter: directional particles alive", 10, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_Emit() {
        ParticleEmitter.clear();
        ParticleConfig cfg = new ParticleConfig();
        cfg.speedMin = 0;
        cfg.speedMax = 0;
        cfg.lifetimeMin = 1f;
        cfg.lifetimeMax = 1f;
        cfg.gravity = 0f;
        ParticleEmitter.emit(cfg, 8, 50f, 50f);
        assertEqual("ParticleEmitter: emit count", 8, ParticleEmitter.getParticleCount());

        // With zero speed and zero gravity, particles shouldn't move
        ParticleEmitter.update(0.5f);
        assertEqual("ParticleEmitter: static particles still alive", 8, ParticleEmitter.getParticleCount());
    }

    private void testParticleEmitter_GlobalGravity() {
        ParticleEmitter.clear();
        ParticleEmitter.setGlobalGravity(100f); // strong downward pull
        ParticleConfig cfg = new ParticleConfig();
        cfg.speedMin = 0;
        cfg.speedMax = 0;
        cfg.lifetimeMin = 1f;
        cfg.lifetimeMax = 1f;
        cfg.gravity = 0f; // per-particle gravity is 0, but global overrides
        ParticleEmitter.emit(cfg, 1, 0f, 0f);
        ParticleEmitter.update(0.5f);
        // With global gravity 100 * 0.5 = 50 px/s velocity, particles should still be alive
        assertEqual("ParticleEmitter: global gravity particles alive", 1, ParticleEmitter.getParticleCount());

        // Reset global gravity
        ParticleEmitter.setGlobalGravity(0f);
    }

    private void testParticleEmitter_ConfigDefaults() {
        ParticleConfig cfg = new ParticleConfig();
        assertEqual("ParticleConfig: default lifetimeMin", 0.5f, cfg.lifetimeMin);
        assertEqual("ParticleConfig: default lifetimeMax", 1.5f, cfg.lifetimeMax);
        assertEqual("ParticleConfig: default speedMin", 20f, cfg.speedMin);
        assertEqual("ParticleConfig: default speedMax", 80f, cfg.speedMax);
        assertEqual("ParticleConfig: default gravity", 0f, cfg.gravity);
        assertEqual("ParticleConfig: default startSize", 4f, cfg.startSize);
        assertEqual("ParticleConfig: default endSize", 1f, cfg.endSize);
        assertTrue("ParticleConfig: default fadeOut", cfg.fadeOut);
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected true)"); failed++; }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected false)"); failed++; }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected non-null)"); failed++; }
    }
}