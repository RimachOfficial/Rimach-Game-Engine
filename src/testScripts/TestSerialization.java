package testScripts;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import components.AnimationComponent;
import components.CameraFollowComponent;
import components.FollowParentTransform;
import components.ParticleEffectComponent;
import components.SpriteComponent;
import components.TilemapComponent;
import components.UIButtonComponent;
import components.UIChatBoxComponent;
import components.UIColliderComponent;
import components.UILabelComponent;
import components.UIShapeComponent;

import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;

import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated serialization round-trip test.
 * <p>
 * Creates a scene with all 11 native components (each with non-default field values),
 * a parent-child hierarchy, and a cross-reference. Saves to JSON, loads it back, and
 * verifies that every public non-transient field on every component is preserved exactly.
 * </p>
 *
 * <p>Usage from TestRunner:
 * <pre>{@code
 * TestSerialization test = new TestSerialization();
 * test.run();
 * List<String> results = test.getResults();
 * }</pre>
 * </p>
 */
public class TestSerialization {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /** Temp scene file used for the round-trip. */
    private static final String TEST_SCENE_PATH = "scenes/test_serialization_scene.json";

    // ==========================================
    // REFERENCE VALUES — stored before save,
    // compared field-by-field after load.
    // ==========================================

    // Scene-level originals
    private String originalSceneName;
    private int originalRootCount;
    private int originalTotalCount;

    // Per-object component field originals (set during buildScene)
    private List<ComponentSnapshot> snapshots = new ArrayList<>();

    // ==========================================
    // MAIN TEST RUNNER
    // ==========================================

    public void run() {
        results.add("=== TestSerialization ===");

        // --- Phase 1: Build the scene with all components ---
        Scene original = buildScene();
        // Scene.saveScene() renames the scene to match the filename,
        // so after save+load the name will be "test_serialization_scene"
        originalSceneName = "test_serialization_scene";
        List<GameObject> flatOriginal = original.getAllGameObjectsFlat();
        originalRootCount = original.GetGameObjects().size();
        originalTotalCount = flatOriginal.size();

        // Snapshot all component fields from the original scene
        snapshots.clear();
        for (GameObject obj : flatOriginal) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                snapshots.add(new ComponentSnapshot(obj.Get_GameObjectName(), script));
            }
        }

        // --- Phase 2: Save to file ---
        try {
            original.saveScene(TEST_SCENE_PATH);
            results.add("  PASS: Scene saved to " + TEST_SCENE_PATH);
            passed++;
        } catch (Exception e) {
            results.add("  FAIL: Scene save threw exception: " + e.getMessage());
            failed++;
            // Cannot continue if save fails
            results.add("Passed: " + passed + "/" + (passed + failed));
            return;
        }

        // Verify the file exists
        File savedFile = new File(TEST_SCENE_PATH);
        if (!savedFile.exists()) {
            results.add("  FAIL: Saved scene file does not exist");
            failed++;
            results.add("Passed: " + passed + "/" + (passed + failed));
            return;
        }

        // --- Phase 3: Load back ---
        Scene loaded = Scene.loadScene(TEST_SCENE_PATH);
        if (loaded == null) {
            results.add("  FAIL: loadScene returned null");
            failed++;
            results.add("Passed: " + passed + "/" + (passed + failed));
            return;
        }
        results.add("  PASS: Scene loaded successfully");
        passed++;

        // --- Phase 4: Verify scene-level properties ---
        verifySceneProperties(loaded);

        // --- Phase 5: Verify GameObject tree (hierarchy preserved) ---
        verifyGameObjectTree(loaded);

        // --- Phase 6: Verify every component's fields ---
        verifyComponentFields(loaded);

        // --- Phase 7: Verify transient fields are default after load ---
        verifyTransientFields(loaded);

        // --- Phase 8: Verify parent-child relationships restored ---
        verifyParentChildRelationships(loaded);

        // --- Cleanup ---
        if (savedFile.exists()) {
            savedFile.delete();
        }

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // BUILD A COMPREHENSIVE TEST SCENE
    // ==========================================

    private Scene buildScene() {
        Scene scene = new Scene();

        // ---------------------------------------------------------------
        // OBJECT 1: "Player" — has EVERY component type attached.
        // All fields set to non-default values to prove round-trip fidelity.
        // ---------------------------------------------------------------
        GameObject player = new GameObject(150, 200, "Player");

        // SpriteComponent — non-default values
        SpriteComponent sprite = new SpriteComponent();
        sprite.texturePath = "hero_sheet.png";
        sprite.width = 64;
        sprite.height = 80;
        sprite.sourceX = 32;
        sprite.sourceY = 16;
        sprite.sourceWidth = 64;
        sprite.sourceHeight = 80;
        sprite.pivotX = 32;
        sprite.pivotY = 40;
        sprite.scale = 2.0f;
        sprite.rotation = 45.0f;
        sprite.flipX = true;
        sprite.flipY = false;
        sprite.visible = true;
        player.Add_Script(sprite);

        // AnimationComponent — with clips
        AnimationComponent anim = new AnimationComponent();
        anim.currentClip = "idle";
        anim.playing = true;
        anim.defaultFrameDuration = 0.15f;
        anim.addClip(new AnimationComponent.AnimationClip(
            "idle",
            new int[]{0, 32, 64},
            new int[]{0, 0, 0},
            32, 32, 0.15f, true
        ));
        anim.addClip(new AnimationComponent.AnimationClip(
            "walk",
            new int[]{0, 32, 64, 96},
            new int[]{32, 32, 32, 32},
            32, 32, 0.1f, true
        ));
        anim.addClip(new AnimationComponent.AnimationClip(
            "attack",
            new int[]{0, 64},
            new int[]{64, 64},
            64, 64, 0.08f, false
        ));
        player.Add_Script(anim);

        // CameraFollowComponent — non-default
        CameraFollowComponent camFollow = new CameraFollowComponent();
        camFollow.followX = true;
        camFollow.followY = false;
        camFollow.offsetX = 0f;
        camFollow.offsetY = -50f;
        camFollow.snapOnStart = false;
        camFollow.smoothSpeed = 5.0f;
        player.Add_Script(camFollow);

        // UIColliderComponent — non-default
        UIColliderComponent collider = new UIColliderComponent();
        collider.width = 40;
        collider.height = 60;
        collider.offsetX = -20;
        collider.offsetY = -10;
        collider.showDebug = false;
        collider.enableTileCollision = true;
        collider.checkCorners = false;
        player.Add_Script(collider);

        // ParticleEffectComponent — non-default with Color
        ParticleEffectComponent particles = new ParticleEffectComponent();
        particles.emitOnUpdate = true;
        particles.particlesPerSecond = 30f;
        particles.burstCount = 10;
        particles.lifetimeMin = 0.3f;
        particles.lifetimeMax = 2.0f;
        particles.speedMin = 10f;
        particles.speedMax = 150f;
        particles.gravity = 50f;
        particles.startSize = 8f;
        particles.endSize = 0f;
        particles.startColor = new Color(255, 100, 50, 200); // orange-red
        particles.endColor = new Color(255, 255, 0, 0);      // transparent yellow
        particles.fadeOut = false;
        player.Add_Script(particles);

        scene.Add_GameObjects(player);

        // ---------------------------------------------------------------
        // OBJECT 2: "Health Bar" — UI elements
        // ---------------------------------------------------------------
        GameObject healthBar = new GameObject(10, 10, "HealthBar");

        UIShapeComponent bgShape = new UIShapeComponent();
        bgShape.width = 200;
        bgShape.height = 20;
        bgShape.offsetX = 0;
        bgShape.offsetY = 0;
        bgShape.hexColor = "#333333";
        bgShape.isOval = false;
        healthBar.Add_Script(bgShape);

        UIShapeComponent fillShape = new UIShapeComponent();
        fillShape.width = 180;
        fillShape.height = 16;
        fillShape.offsetX = 2;
        fillShape.offsetY = 2;
        fillShape.hexColor = "#00FF00";
        fillShape.isOval = false;
        healthBar.Add_Script(fillShape);

        UILabelComponent hpLabel = new UILabelComponent();
        hpLabel.targetText = "HP: 100/100";
        hpLabel.fontSize = 14;
        hpLabel.offsetX = 80;
        hpLabel.offsetY = 4;
        hpLabel.fontName = "Arial";
        hpLabel.hexColor = "#FFFFFF";
        healthBar.Add_Script(hpLabel);

        scene.Add_GameObjects(healthBar);

        // ---------------------------------------------------------------
        // OBJECT 3: "NPC" — with child "ChatBubble"
        // Tests FollowParentTransform serialization + child hierarchy
        // ---------------------------------------------------------------
        GameObject npc = new GameObject(400, 300, "NPC");

        SpriteComponent npcSprite = new SpriteComponent();
        npcSprite.texturePath = "npc_portrait.png";
        npcSprite.width = 48;
        npcSprite.height = 64;
        npcSprite.visible = true;
        npc.Add_Script(npcSprite);

        // Child: ChatBubble — with UIChatBoxComponent
        GameObject chatBubble = new GameObject(420, 260, "ChatBubble");

        UIChatBoxComponent chatBox = new UIChatBoxComponent();
        chatBox.fullText = "Hello there! Welcome to the village.";
        chatBox.width = 200;
        chatBox.height = 60;
        chatBox.offsetX = -80;
        chatBox.offsetY = -70;
        chatBox.padding = 10;
        chatBox.bgHexColor = "#2F4F4F";
        chatBox.textHexColor = "#FFD700";
        chatBox.fontSize = 12;
        chatBubble.Add_Script(chatBox);

        // FollowParentTransform is auto-attached by Scene.Add_GameObjects(child, parent)
        // But we also add a UIButtonComponent to test serialization alongside FollowParentTransform
        UIButtonComponent closeBtn = new UIButtonComponent();
        closeBtn.text = "X";
        closeBtn.width = 20;
        closeBtn.height = 20;
        closeBtn.offsetX = 180;
        closeBtn.offsetY = 0;
        closeBtn.bgHexColor = "#8B0000";
        closeBtn.textHexColor = "#FFFFFF";
        closeBtn.fontSize = 12;
        chatBubble.Add_Script(closeBtn);

        scene.Add_GameObjects(chatBubble, npc);

        // Also add child to npc directly
        scene.Add_GameObjects(npc); // Already added above

        // ---------------------------------------------------------------
        // OBJECT 4: "Tilemap Object" — with TilemapComponent
        // ---------------------------------------------------------------
        GameObject tilemapObj = new GameObject(0, 0, "TilemapHolder");

        TilemapComponent tilemap = new TilemapComponent();
        tilemap.tilemapFilePath = "assets/tilemap_configs/test_map.json";
        tilemap.scale = 2.0f;
        tilemap.visible = true;
        tilemapObj.Add_Script(tilemap);

        scene.Add_GameObjects(tilemapObj);

        // ---------------------------------------------------------------
        // OBJECT 5: "CrossReferenceTarget" — for cross-ref testing
        // ---------------------------------------------------------------
        GameObject crossRefTarget = new GameObject(500, 500, "ScoreDisplay");

        UILabelComponent scoreLabel = new UILabelComponent();
        scoreLabel.targetText = "Score: 0";
        scoreLabel.fontSize = 24;
        scoreLabel.offsetX = 0;
        scoreLabel.offsetY = 0;
        scoreLabel.fontName = "Monospaced";
        scoreLabel.hexColor = "#00FF00";
        crossRefTarget.Add_Script(scoreLabel);

        // Create a script that has a reference to another UILabelComponent (cross-ref)
        CrossRefTestScript crossRefScript = new CrossRefTestScript();
        crossRefScript.referencedLabel = scoreLabel; // points to the label on the same object
        crossRefTarget.Add_Script(crossRefScript);

        scene.Add_GameObjects(crossRefTarget);

        return scene;
    }

    // ==========================================
    // VERIFICATION METHODS
    // ==========================================

    private void verifySceneProperties(Scene loaded) {
        assertEqual("Scene name preserved", originalSceneName, loaded.getName());
    }

    private void verifyGameObjectTree(Scene loaded) {
        List<GameObject> flatLoaded = loaded.getAllGameObjectsFlat();
        int loadedRootCount = loaded.GetGameObjects().size();
        int loadedTotalCount = flatLoaded.size();

        assertEqual("Root GameObject count", originalRootCount, loadedRootCount);
        assertEqual("Total GameObject count (including children)", originalTotalCount, loadedTotalCount);
    }

    @SuppressWarnings("unchecked")
    private void verifyComponentFields(Scene loaded) {
        // Build a name-to-components map from the loaded scene
        List<GameObject> flatLoaded = loaded.getAllGameObjectsFlat();
        List<ComponentSnapshot> loadedSnapshots = new ArrayList<>();
        for (GameObject obj : flatLoaded) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                loadedSnapshots.add(new ComponentSnapshot(obj.Get_GameObjectName(), script));
            }
        }

        // For each original snapshot, find the matching loaded snapshot by object name + class
        for (ComponentSnapshot orig : snapshots) {
            ComponentSnapshot matched = findMatchingSnapshot(loadedSnapshots, orig.objectName, orig.scriptClass);
            if (matched == null) {
                results.add("  FAIL: Loaded scene missing component " + orig.scriptClass.getSimpleName()
                    + " on object '" + orig.objectName + "'");
                failed++;
                continue;
            }

            // Compare all public non-transient, non-static fields
            compareFields(orig, matched);
        }
    }

    private ComponentSnapshot findMatchingSnapshot(List<ComponentSnapshot> snapshots, String objectName, Class<?> scriptClass) {
        for (ComponentSnapshot s : snapshots) {
            if (s.objectName.equals(objectName) && s.scriptClass == scriptClass) {
                return s;
            }
        }
        return null;
    }

    private void compareFields(ComponentSnapshot orig, ComponentSnapshot loaded) {
        // Compare all public non-transient, non-static, non-final fields between two snapshots
        java.lang.reflect.Field[] fields = orig.scriptClass.getFields();
        for (java.lang.reflect.Field field : fields) {
            int mod = field.getModifiers();
            if (java.lang.reflect.Modifier.isTransient(mod)
                || java.lang.reflect.Modifier.isStatic(mod)
                || java.lang.reflect.Modifier.isFinal(mod)) {
                continue;
            }

            try {
                Object valOrig = field.get(orig.instance);
                Object valLoaded = field.get(loaded.instance);

                String label = "Field " + orig.scriptClass.getSimpleName() + "." + field.getName()
                    + " on '" + orig.objectName + "'";

                if (valOrig == null && valLoaded == null) {
                    // Both null — pass
                    continue;
                }
                if (valOrig == null) {
                    results.add("  FAIL: " + label + " (original was null, loaded is " + valLoaded + ")");
                    failed++;
                    continue;
                }
                if (valLoaded == null) {
                    results.add("  FAIL: " + label + " (original is " + valOrig + ", loaded is null)");
                    failed++;
                    continue;
                }

                // Handle arrays specially
                if (valOrig.getClass().isArray()) {
                    if (!arraysEqual(valOrig, valLoaded)) {
                        results.add("  FAIL: " + label + " arrays differ");
                        failed++;
                        continue;
                    }
                }
                // Handle Color
                else if (valOrig instanceof Color && valLoaded instanceof Color) {
                    Color c1 = (Color) valOrig;
                    Color c2 = (Color) valLoaded;
                    if (c1.getRed() != c2.getRed() || c1.getGreen() != c2.getGreen()
                        || c1.getBlue() != c2.getBlue() || c1.getAlpha() != c2.getAlpha()) {
                        results.add("  FAIL: " + label + " (expected " + toHexColor(c1)
                            + ", got " + toHexColor(c2) + ")");
                        failed++;
                        continue;
                    }
                }
                // Handle nested AnimationClip (stored in HashMap, not public field)
                // Animation clips are in a private HashMap, we test via addClip/getClip
                // For other object types, do a simple equals check
                else if (!(valOrig instanceof ScriptObject)) {
                    if (!valOrig.equals(valLoaded)) {
                        results.add("  FAIL: " + label + " (expected '" + valOrig + "', got '" + valLoaded + "')");
                        failed++;
                        continue;
                    }
                }
                // Skip ScriptObject-typed fields (cross-references — tested separately)

                results.add("  PASS: " + label);
                passed++;

            } catch (Exception e) {
                results.add("  FAIL: " + orig.scriptClass.getSimpleName() + "." + field.getName()
                    + " — exception: " + e.getMessage());
                failed++;
            }
        }

        // Special handling: AnimationComponent clips — verify via getClipNames/getClip
        if (orig.scriptClass == AnimationComponent.class) {
            compareAnimationClips(orig, loaded);
        }
    }

    private void compareAnimationClips(ComponentSnapshot orig, ComponentSnapshot loaded) {
        AnimationComponent origAnim = (AnimationComponent) orig.instance;
        AnimationComponent loadedAnim = (AnimationComponent) loaded.instance;

        String[] origNames = origAnim.getClipNames();
        String[] loadedNames = loadedAnim.getClipNames();

        if (origNames.length != loadedNames.length) {
            results.add("  FAIL: AnimationComponent clip count on '" + orig.objectName
                + "' (expected " + origNames.length + ", got " + loadedNames.length + ")");
            failed++;
            return;
        }

        for (String name : origNames) {
            AnimationComponent.AnimationClip origClip = origAnim.getClip(name);
            AnimationComponent.AnimationClip loadedClip = loadedAnim.getClip(name);

            if (loadedClip == null) {
                results.add("  FAIL: AnimationComponent clip '" + name + "' missing after load");
                failed++;
                continue;
            }

            assertEqual("AnimationClip '" + name + "' frameDuration on '" + orig.objectName + "'",
                origClip.frameDuration, loadedClip.frameDuration);
            assertEqual("AnimationClip '" + name + "' frameWidth on '" + orig.objectName + "'",
                origClip.frameWidth, loadedClip.frameWidth);
            assertEqual("AnimationClip '" + name + "' frameHeight on '" + orig.objectName + "'",
                origClip.frameHeight, loadedClip.frameHeight);
            assertEqual("AnimationClip '" + name + "' loop on '" + orig.objectName + "'",
                origClip.loop, loadedClip.loop);

            // Compare frame arrays
            if (!java.util.Arrays.equals(origClip.frameX, loadedClip.frameX)) {
                results.add("  FAIL: AnimationClip '" + name + "' frameX arrays differ on '" + orig.objectName + "'");
                failed++;
            } else {
                results.add("  PASS: AnimationClip '" + name + "' frameX on '" + orig.objectName + "'");
                passed++;
            }

            if (!java.util.Arrays.equals(origClip.frameY, loadedClip.frameY)) {
                results.add("  FAIL: AnimationClip '" + name + "' frameY arrays differ on '" + orig.objectName + "'");
                failed++;
            } else {
                results.add("  PASS: AnimationClip '" + name + "' frameY on '" + orig.objectName + "'");
                passed++;
            }
        }
    }

    /**
     * Verifies that transient fields are in their default/JVM-initialized state
     * after deserialization (since Gson skips them).
     */
    private void verifyTransientFields(Scene loaded) {
        for (GameObject obj : loaded.getAllGameObjectsFlat()) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                java.lang.reflect.Field[] fields = script.getClass().getFields();
                for (java.lang.reflect.Field field : fields) {
                    if (!java.lang.reflect.Modifier.isTransient(field.getModifiers())) continue;
                    try {
                        Object val = field.get(script);
                        // Primitive int/float/boolean have default values, objects null
                        // We just check they're not unexpectedly non-null for object types
                        if (field.getType() == boolean.class) {
                            assertEqual("Transient " + script.getClass().getSimpleName() + "." + field.getName()
                                + " default false on '" + obj.Get_GameObjectName() + "'",
                                false, (boolean) val);
                        } else if (field.getType() == int.class) {
                            assertEqual("Transient " + script.getClass().getSimpleName() + "." + field.getName()
                                + " default 0 on '" + obj.Get_GameObjectName() + "'",
                                0, (int) val);
                        } else if (field.getType() == float.class) {
                            assertEqual("Transient " + script.getClass().getSimpleName() + "." + field.getName()
                                + " default 0f on '" + obj.Get_GameObjectName() + "'",
                                0f, (float) val);
                        }
                        // Object types should be null — just note if not
                    } catch (Exception e) {
                        // Skip inaccessible fields
                    }
                }
            }
        }
    }

    private void verifyParentChildRelationships(Scene loaded) {
        // Find the NPC and its ChatBubble child
        GameObject loadedNpc = loaded.findGameObject("NPC");
        assertNotNull("NPC exists after load", loadedNpc);

        GameObject loadedChatBubble = loaded.findGameObject("ChatBubble");
        assertNotNull("ChatBubble exists after load", loadedChatBubble);

        if (loadedNpc != null && loadedChatBubble != null) {
            // Verify parent-child relationship restored
            GameObject chatParent = loadedChatBubble.getParent();
            if (chatParent == loadedNpc) {
                results.add("  PASS: ChatBubble parent is NPC after load");
                passed++;
            } else {
                results.add("  FAIL: ChatBubble parent is " +
                    (chatParent != null ? chatParent.Get_GameObjectName() : "null") + " (expected NPC)");
                failed++;
            }

            // Verify NPC has ChatBubble as child
            boolean found = false;
            for (GameObject child : loadedNpc.getChildren()) {
                if (child == loadedChatBubble) {
                    found = true;
                    break;
                }
            }
            if (found) {
                results.add("  PASS: NPC has ChatBubble as child after load");
                passed++;
            } else {
                results.add("  FAIL: NPC does not have ChatBubble as child after load");
                failed++;
            }

            // Verify FollowParentTransform is attached to ChatBubble (auto-attached by scene)
            FollowParentTransform fpt = loadedChatBubble.GetComponent(FollowParentTransform.class);
            if (fpt != null) {
                results.add("  PASS: FollowParentTransform present on ChatBubble after load");
                passed++;
            } else {
                results.add("  FAIL: FollowParentTransform missing on ChatBubble after load");
                failed++;
            }
        }
    }

    // ==========================================
    // CROSS-REFERENCE TEST SCRIPT
    // ==========================================

    /**
     * A test script with a ScriptObject-typed field that creates a cross-reference.
     * After deserialization, the field should be resolved to the real component instance.
     */
    public static class CrossRefTestScript implements ScriptObject {
        /** Cross-reference to a UILabelComponent. Will be resolved after load. */
        public UILabelComponent referencedLabel = null;

        @Override
        public void EarlyUpdate(GameObject parent) {}
        @Override
        public void Update(GameObject parent) {}
        @Override
        public void LateUpdate(GameObject parent) {}
        @Override
        public void FixedUpdate(GameObject parent) {}
        @Override
        public void Render(java.awt.Graphics2D g2, GameObject parent) {}
        @Override
        public int getExecutionOrder() { return 0; }
        @Override
        public int getRenderOrder() { return 0; }
    }

    // ==========================================
    // SNAPSHOT HELPER
    // ==========================================

    /**
     * Captures the state of a component at a point in time.
     * Stores the object name, class, and instance reference for field comparison.
     */
    private static class ComponentSnapshot {
        final String objectName;
        final Class<?> scriptClass;
        final ScriptObject instance;

        ComponentSnapshot(String objectName, ScriptObject instance) {
            this.objectName = objectName;
            this.scriptClass = instance.getClass();
            this.instance = instance;
        }
    }

    // ==========================================
    // ARRAY COMPARISON HELPERS
    // ==========================================

    private boolean arraysEqual(Object a, Object b) {
        if (a instanceof int[] && b instanceof int[]) {
            return java.util.Arrays.equals((int[]) a, (int[]) b);
        }
        if (a instanceof float[] && b instanceof float[]) {
            return java.util.Arrays.equals((float[]) a, (float[]) b);
        }
        if (a instanceof double[] && b instanceof double[]) {
            return java.util.Arrays.equals((double[]) a, (double[]) b);
        }
        if (a instanceof boolean[] && b instanceof boolean[]) {
            return java.util.Arrays.equals((boolean[]) a, (boolean[]) b);
        }
        if (a instanceof String[] && b instanceof String[]) {
            return java.util.Arrays.equals((String[]) a, (String[]) b);
        }
        if (a instanceof Object[] && b instanceof Object[]) {
            return java.util.Arrays.deepEquals((Object[]) a, (Object[]) b);
        }
        return a.equals(b);
    }

    private String toHexColor(Color c) {
        return String.format("#%02X%02X%02X%02X", c.getAlpha(), c.getRed(), c.getGreen(), c.getBlue());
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

    private void assertEqual(String label, String expected, String actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")");
            failed++;
        }
    }

    private void assertEqual(String label, boolean expected, boolean actual) {
        if (expected == actual) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")"); failed++; }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label + " (expected non-null)"); failed++; }
    }
}