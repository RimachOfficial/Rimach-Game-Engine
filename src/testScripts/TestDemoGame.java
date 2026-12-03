package testScripts;

import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import components.AnimationComponent;
import components.CameraFollowComponent;
import components.LightComponent;
import components.SpriteComponent;
import components.TilemapComponent;
import components.UIButtonComponent;
import components.UIChatBoxComponent;
import components.UIColliderComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.PlayerSpawning;
import engine.Scene;
import engine.SceneLoader;
import engine.ScriptHooks;
import engine.ScriptObject;
import engine.ScriptObjectAdapter;
import engine.TextureManager;
import userScripts.EnemyAI;
import userScripts.HealthSystem;
import userScripts.InventorySystem;
import userScripts.LootDrop;
import userScripts.MenuController;
import userScripts.NightManager;
import userScripts.StoryManager;
import userScripts.SurvivalHUDScript;
import userScripts.UpgradePoint;

/**
 * The shipped demo, "Last Light": a night-survival level built only from the
 * engine's components and userScripts, showing every engine feature except
 * networking. These tests press Play on the real scene files and drive them
 * with real game loop ticks, key presses and clicks.
 */
public class TestDemoGame {

    private static final float DT = 1f / 60f;
    private static final String SCENE = "scenes/DEMO_scene.json";
    private static final String ENDING = "scenes/DEMO_ending_scene.json";

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("=== TestDemoGame ===");
        // Other tests point the asset folders at exports; the demo uses the project's own
        String[] savedDirs = {engine.EngineSettings.texturesDir, engine.EngineSettings.tilemapsDir,
            engine.EngineSettings.tilemapConfigsDir, engine.EngineSettings.slicingConfigsDir,
            engine.EngineSettings.audioDir, engine.EngineSettings.prefabsDir};
        engine.EngineSettings.configureForStandalone("assets");
        // Scenes loaded here use the classes these tests were built with, not the editor's bin/
        String scriptDir = ScriptObjectAdapter.getScriptClassDir();
        ScriptObjectAdapter.setScriptClassDir("");
        try {
            runAll();
        } finally {
            ScriptObjectAdapter.setScriptClassDir(scriptDir);
            EngineContext.setGamePaused(false);
            SceneLoader.reset();
            InputManager.setCurrent(null);
            EnemyAI.clearAll();
            LightSystem.clearLights();
            LightSystem.setCollisionSystem(null);
            engine.EngineSettings.texturesDir = savedDirs[0];
            engine.EngineSettings.tilemapsDir = savedDirs[1];
            engine.EngineSettings.tilemapConfigsDir = savedDirs[2];
            engine.EngineSettings.slicingConfigsDir = savedDirs[3];
            engine.EngineSettings.audioDir = savedDirs[4];
            engine.EngineSettings.prefabsDir = savedDirs[5];
        }
        results.add("TestDemoGame: " + passed + " passed, " + failed + " failed");
    }

    private void runAll() {
        guard("testTheDemoUsesOnlyTheEngineScripts", this::testTheDemoUsesOnlyTheEngineScripts);
        guard("testEveryEngineFeatureHasASpot", this::testEveryEngineFeatureHasASpot);
        guard("testTheFinishedGameDrawsNoDebugInfo", this::testTheFinishedGameDrawsNoDebugInfo);
        guard("testTheDemoAssetsShipWithTheEngine", this::testTheDemoAssetsShipWithTheEngine);
        guard("testPlayOpensTheMainMenu", this::testPlayOpensTheMainMenu);
        guard("testStartBeginsTheStory", this::testStartBeginsTheStory);
        guard("testEscPausesAndResumes", this::testEscPausesAndResumes);
        guard("testHouseWallsBlockThePlayer", this::testHouseWallsBlockThePlayer);
        guard("testCratesFillTheBag", this::testCratesFillTheBag);
        guard("testShootingAZombieDown", this::testShootingAZombieDown);
        guard("testMaterialsRepairTheCamp", this::testMaterialsRepairTheCamp);
        guard("testTheGateNeedsMaterials", this::testTheGateNeedsMaterials);
        guard("testNightFallsAndTheHordeComes", this::testNightFallsAndTheHordeComes);
        guard("testTheStoryEndsWithTheHelicopter", this::testTheStoryEndsWithTheHelicopter);
        guard("testTheEndingCanPlayAgain", this::testTheEndingCanPlayAgain);
        guard("testRStartsTheLevelOver", this::testRStartsTheLevelOver);
        // Second playtest
        guard("testDyingRespawnsAtTheCamp", this::testDyingRespawnsAtTheCamp);
        guard("testZombiesAreSlowerThanTheWalkingPlayer", this::testZombiesAreSlowerThanTheWalkingPlayer);
        guard("testAZombieTakesAWhileToKillYou", this::testAZombieTakesAWhileToKillYou);
        guard("testTheHelicopterOnlyComesAfterTheFirstNight", this::testTheHelicopterOnlyComesAfterTheFirstNight);
        guard("testNightZombiesHeadForTheCamp", this::testNightZombiesHeadForTheCamp);
        guard("testShotsGoWhereYouClick", this::testShotsGoWhereYouClick);
        guard("testTheHudExplainsItself", this::testTheHudExplainsItself);
        guard("testTheHudStaysOffTheMenu", this::testTheHudStaysOffTheMenu);
        guard("testTheStoryBoxGetsOutOfTheWay", this::testTheStoryBoxGetsOutOfTheWay);
    }

    public List<String> getResults() {
        return results;
    }

    private void guard(String name, Runnable test) {
        try {
            test.run();
        } catch (RuntimeException e) {
            check(false, name + " threw " + e);
        }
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

    /**
     * A scene file after pressing Play, driven by real game loop ticks, key
     * presses and clicks. A scene load swaps in the new scene.
     */
    private static final class Play {
        Scene scene;
        final CollisionSystem cs = new CollisionSystem();
        final InputManager input = new InputManager();
        final Camera camera = new Camera(768, 432);
        final javax.swing.JPanel source = new javax.swing.JPanel();

        Play(String path) {
            SceneLoader.reset();
            EngineContext.setGamePaused(false);
            EnemyAI.clearAll();
            scene = Scene.loadScene(path);
            if (scene == null) throw new IllegalStateException("no scene at " + path);
            scene.setFilePath(path);
            PlayerSpawning.prepareLocalPlay(scene);
            EngineContext.initialize(cs, scene);
            EngineContext.setDeltaSec(DT);
            InputManager.setCurrent(input);
            Camera.setCurrent(camera);
            LightSystem.setCollisionSystem(cs);
            ScriptHooks.notifyPlayStarted(scene);
            frames(2);
        }

        GameObject player() { return scene.findGameObject("Player"); }
        GameObject find(String name) { return scene.findGameObject(name); }

        void frames(int n) {
            for (int i = 0; i < n; i++) scene = GameLoopRunner.tick(DT, camera, cs, scene, input);
        }

        void key(int code, boolean down) {
            KeyEvent e = new KeyEvent(source, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
            if (down) input.keyPressed(e); else input.keyReleased(e);
        }

        void tap(int code) {
            key(code, true);
            key(code, false);
            frames(1);
        }

        void click(int x, int y) {
            input.mouseMoved(new MouseEvent(source, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false, MouseEvent.NOBUTTON));
            input.mousePressed(new MouseEvent(source, MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
            input.mouseReleased(new MouseEvent(source, MouseEvent.MOUSE_RELEASED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1));
            frames(1);
        }

        /** Clicks the middle of a screen-space button. */
        void clickButton(String name) {
            GameObject o = find(name);
            UIButtonComponent b = o.GetComponent(UIButtonComponent.class);
            click(o.getGameObject_XPos() + b.offsetX + b.width / 2, o.getGameObject_YPos() + b.offsetY + b.height / 2);
        }

        void start() {
            clickButton("Start Button");
            frames(1);
        }

        void walkOnto(GameObject target) {
            moveTo(target.getGameObject_XPos(), target.getGameObject_YPos());
        }

        void moveTo(int x, int y) {
            GameObject p = player();
            PlayerSpawning.moveTo(p, x, y);
            cs.syncColliderPosition(p);
            frames(3);
        }

        <T extends ScriptObject> T script(String object, Class<T> type) {
            GameObject o = find(object);
            return o == null ? null : o.GetComponent(type);
        }

        void stop() {
            SceneLoader.reset();
            ScriptHooks.notifyPlayStopped(scene);
            EngineContext.setGamePaused(false);
            InputManager.setCurrent(null);
            EnemyAI.clearAll();
            LightSystem.clearLights();
            LightSystem.setCollisionSystem(null);
        }
    }

    private static List<ScriptObject> allScripts(Scene scene) {
        List<ScriptObject> out = new ArrayList<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) out.addAll(o.getGameObjectScripts());
        return out;
    }

    private static Set<String> classNames(Scene scene) {
        Set<String> names = new TreeSet<>();
        for (ScriptObject s : allScripts(scene)) names.add(s.getClass().getName());
        return names;
    }

    private static <T> List<T> all(Scene scene, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (ScriptObject s : allScripts(scene)) if (type.isInstance(s)) out.add(type.cast(s));
        return out;
    }

    private static List<GameObject> named(Scene scene, String prefix) {
        List<GameObject> out = new ArrayList<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.Get_GameObjectName().startsWith(prefix)) out.add(o);
        }
        return out;
    }

    // ==========================================
    // WHAT THE DEMO IS MADE OF
    // ==========================================

    private void testTheDemoUsesOnlyTheEngineScripts() {
        check(!new File("src/demo").exists(), "There are no demo-only scripts (src/demo is gone)");
        for (String path : new String[] {SCENE, ENDING}) {
            Scene scene = Scene.loadScene(path);
            if (scene == null) {
                check(false, path + " loads");
                continue;
            }
            Set<String> other = new TreeSet<>();
            for (String n : classNames(scene)) {
                if (!n.startsWith("components.") && !n.startsWith("userScripts.")) other.add(n);
            }
            check(other.isEmpty(), path + " is built only from components and userScripts " + other);
        }
    }

    private void testEveryEngineFeatureHasASpot() {
        Scene scene = Scene.loadScene(SCENE);
        Scene ending = Scene.loadScene(ENDING);
        if (scene == null || ending == null) {
            check(false, "Both demo scenes load");
            return;
        }
        Set<String> used = classNames(scene);
        used.addAll(classNames(ending));
        String[] wanted = {
            "components.TilemapComponent", "components.SpriteComponent", "components.AnimationComponent",
            "components.LightComponent", "components.ParticleEffectComponent", "components.SFXPlayerComponent",
            "components.MusicPlayerComponent", "components.CameraFollowComponent", "components.PlayerSpawner",
            "components.UIColliderComponent", "components.UILabelComponent", "components.UIButtonComponent",
            "components.UIShapeComponent", "components.UIChatBoxComponent",
            "userScripts.PlayerController", "userScripts.BulletController", "userScripts.HealthSystem",
            "userScripts.InventorySystem", "userScripts.EnemyAI", "userScripts.NightManager",
            "userScripts.DayNightCycle", "userScripts.StoryManager", "userScripts.TriggerZone",
            "userScripts.LootDrop", "userScripts.UpgradePoint", "userScripts.RespawnManager",
            "userScripts.ExtractionManager", "userScripts.SceneSwitcher", "userScripts.SurvivalHUDScript",
            "userScripts.MenuController"};
        List<String> missing = new ArrayList<>();
        for (String w : wanted) if (!used.contains(w)) missing.add(w);
        check(missing.isEmpty(), "The demo uses every component and gameplay script " + missing);

        TilemapComponent map = all(scene, TilemapComponent.class).isEmpty() ? null : all(scene, TilemapComponent.class).get(0);
        boolean layered = false, solid = false;
        if (map != null) {
            map.loadTilemap(map.tilemapFilePath);
            if (map.tilemapLayeredData != null) {
                layered = map.tilemapLayeredData.layers.size() >= 2;
                for (engine.TilemapLayeredData.Layer l : map.tilemapLayeredData.layers) solid |= l.hasCollision;
            }
        }
        check(layered && solid, "The town is a layered tilemap with a solid layer");

        boolean shadows = false, flicker = false;
        for (LightComponent l : all(scene, LightComponent.class)) {
            shadows |= l.castShadows;
            flicker |= l.flicker;
        }
        check(shadows && flicker, "Some lights cast shadows and some flicker");

        CameraFollowComponent follow = all(scene, CameraFollowComponent.class).isEmpty() ? null
            : all(scene, CameraFollowComponent.class).get(0);
        check(follow != null && follow.boundsWidth > 0 && follow.boundsHeight > 0, "The camera is kept inside the town");

        Set<String> upgrades = new TreeSet<>();
        for (UpgradePoint u : all(scene, UpgradePoint.class)) {
            upgrades.add(u.upgradeId.replaceAll("_.*", ""));
        }
        check(upgrades.contains("barbed") && upgrades.contains("floodlight") && upgrades.contains("gate"),
            "Materials repair barbed wire, a floodlight and a gate " + upgrades);

        boolean screenUi = true;
        for (ScriptObject s : allScripts(scene)) {
            Field f = field(s, "screenSpace");
            if (f != null) screenUi &= getBoolean(f, s);
        }
        check(screenUi, "The menu, story box and other UI sit on the screen");

        check(named(scene, "Bullet").size() >= 4 && named(scene, "ZombiePool_").size() >= 8
                && named(scene, "ZombieDormant_").size() >= 1,
            "Bullets and zombies come from pools placed in the scene");
    }

    private static Field field(Object o, String name) {
        try {
            return o.getClass().getField(name);
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    private static boolean getBoolean(Field f, Object o) {
        try {
            return f.getBoolean(o);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            return false;
        }
    }

    private void testTheFinishedGameDrawsNoDebugInfo() {
        Scene scene = Scene.loadScene(SCENE);
        if (scene == null) {
            check(false, "The demo scene loads");
            return;
        }
        List<String> noisy = new ArrayList<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            for (ScriptObject s : o.getGameObjectScripts()) {
                for (String flag : new String[] {"showDebug", "showLabel", "showPortal", "showDetectionRadius", "showPath"}) {
                    Field f = field(s, flag);
                    if (f != null && f.getType() == boolean.class && getBoolean(f, s)) {
                        noisy.add(o.Get_GameObjectName() + "." + s.getClass().getSimpleName() + "." + flag);
                    }
                }
            }
        }
        check(noisy.isEmpty(), "No script draws debug info in the finished game " + noisy);
    }

    private void testTheDemoAssetsShipWithTheEngine() {
        Scene scene = Scene.loadScene(SCENE);
        if (scene == null) {
            check(false, "The demo scene loads");
            return;
        }
        Set<String> textures = new TreeSet<>();
        for (SpriteComponent s : all(scene, SpriteComponent.class)) textures.add(s.texturePath);
        boolean load = !textures.isEmpty();
        for (String t : textures) load &= new File("assets/textures/" + t).isFile() && TextureManager.getOrLoadTexture(t) != null;
        check(load, "Every demo texture is in assets/textures and loads " + textures);

        Set<String> sounds = new TreeSet<>();
        for (components.SFXPlayerComponent s : all(scene, components.SFXPlayerComponent.class)) sounds.add(s.sfxPath);
        for (components.MusicPlayerComponent m : all(scene, components.MusicPlayerComponent.class)) sounds.add(m.musicPath);
        boolean audio = sounds.size() >= 3;
        for (String a : sounds) audio &= new File(a).isFile();
        check(audio, "The music and sounds ship with the demo " + sounds);

        String ignore = "";
        try {
            ignore = new String(java.nio.file.Files.readAllBytes(new File(".gitignore").toPath()));
        } catch (java.io.IOException e) {
            // no .gitignore: nothing is ignored
        }
        check(ignore.isEmpty() || (ignore.contains("!assets/textures/demo/") && ignore.contains("!assets/audio/demo/")
                && ignore.contains("!assets/tilemap_configs/last_light.json") && ignore.contains("!scenes/DEMO_ending_scene.json")),
            "The demo's images, sounds, tilemap and ending scene are not git-ignored");
    }

    // ==========================================
    // PLAYING IT
    // ==========================================

    private void testPlayOpensTheMainMenu() {
        Play p = new Play(SCENE);
        try {
            MenuController menu = p.script("Menu", MenuController.class);
            int x = p.player().getGameObject_XPos();
            p.key(KeyEvent.VK_D, true);
            p.frames(10);
            p.key(KeyEvent.VK_D, false);
            check(menu != null && menu.isMenuOpen() && EngineContext.isGamePaused() && p.player().getGameObject_XPos() == x,
                "Play opens the main menu, with the town paused behind it");
            check(p.find("Start Button").isActive() && p.find("Title").isActive(), "The menu shows its title and buttons");
        } finally {
            p.stop();
        }
    }

    private void testStartBeginsTheStory() {
        Play p = new Play(SCENE);
        try {
            p.start();
            MenuController menu = p.script("Menu", MenuController.class);
            check(menu != null && !menu.isMenuOpen() && !EngineContext.isGamePaused(), "Start closes the menu and the game runs");
            UIChatBoxComponent box = p.script("Story Box", UIChatBoxComponent.class);
            check(box != null && box.fullText.contains("radio"), "The story box gives the first objective");
            SurvivalHUDScript hud = p.script("HUD", SurvivalHUDScript.class);
            String lines = hud == null ? "" : String.join(" | ", hud.lineTexts(p.scene));
            check(lines.contains("DAY 1") && lines.contains("Health") && lines.contains("Bag"),
                "The HUD shows the day, health and bag (" + lines + ")");
            int x = p.player().getGameObject_XPos();
            p.key(KeyEvent.VK_D, true);
            p.frames(10);
            p.key(KeyEvent.VK_D, false);
            check(p.player().getGameObject_XPos() > x, "The player walks");
        } finally {
            p.stop();
        }
    }

    private void testEscPausesAndResumes() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.tap(KeyEvent.VK_ESCAPE);
            boolean paused = EngineContext.isGamePaused() && p.script("Menu", MenuController.class).isMenuOpen();
            p.tap(KeyEvent.VK_ESCAPE);
            check(paused && !EngineContext.isGamePaused(), "Esc pauses the game with the menu, and Esc again resumes");
        } finally {
            p.stop();
        }
    }

    private void testHouseWallsBlockThePlayer() {
        Play p = new Play(SCENE);
        try {
            p.start();
            // Below the north-west house: its wall face is tile row 5, the path below is row 6
            p.moveTo(5 * 32 + 16, 6 * 32 + 20);
            p.key(KeyEvent.VK_W, true);
            p.frames(30);
            p.key(KeyEvent.VK_W, false);
            check(p.player().getGameObject_YPos() >= 6 * 32, "Walking into a house stops at its wall (y=" + p.player().getGameObject_YPos() + ")");
        } finally {
            p.stop();
        }
    }

    private void testCratesFillTheBag() {
        Play p = new Play(SCENE);
        try {
            p.start();
            GameObject crate = p.find("Crate 1");
            p.walkOnto(crate);
            InventorySystem bag = p.player().GetComponent(InventorySystem.class);
            LootDrop loot = crate.GetComponent(LootDrop.class);
            check(loot.looted && bag.countOf(loot.itemId) == loot.quantity, "Walking onto a crate puts what it holds in the bag");
            AnimationComponent anim = crate.GetComponent(AnimationComponent.class);
            check(anim != null && "looted".equals(anim.currentClip), "The crate shows that it is empty");
            GameObject med = p.find("Med Bag 1");
            p.walkOnto(med);
            check(!med.isActive() && bag.countOf("medicine") > 0, "A medicine bag is picked up and disappears");
        } finally {
            p.stop();
        }
    }

    private void testShootingAZombieDown() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.moveTo(18 * 32, 12 * 32 + 16);
            p.key(KeyEvent.VK_D, true);
            p.frames(1);
            p.key(KeyEvent.VK_D, false);
            GameObject z = p.find("ZombiePool_1");
            NightManager night = p.script("Night", NightManager.class);
            PlayerSpawning.moveTo(z, p.player().getGameObject_XPos() + 90, p.player().getGameObject_YPos());
            p.cs.syncColliderPosition(z);
            HealthSystem zh = z.GetComponent(HealthSystem.class);
            for (int i = 0; i < 20 && zh.isAlive(); i++) {
                p.tap(KeyEvent.VK_SPACE);
                p.frames(14);
            }
            p.frames(2);
            check(zh.isDead, "Bullets bring a zombie down");
            check(z.getGameObject_XPos() == night.hiddenX, "The dead zombie goes back into the pool");
        } finally {
            p.stop();
        }
    }

    private void testMaterialsRepairTheCamp() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.player().GetComponent(InventorySystem.class).add("materials", 6);
            GameObject flood = p.find("Camp Floodlight");
            float before = flood.GetComponent(LightComponent.class).intensity;
            p.walkOnto(flood);
            check(flood.GetComponent(UpgradePoint.class).repaired && flood.GetComponent(LightComponent.class).intensity > before,
                "Materials switch on the camp floodlight");
            GameObject barricade = p.find("Barricade East");
            p.walkOnto(barricade);
            AnimationComponent anim = barricade.GetComponent(AnimationComponent.class);
            check(barricade.GetComponent(UpgradePoint.class).repaired && "repaired".equals(anim.currentClip),
                "Materials rebuild a barricade, and it looks rebuilt");
        } finally {
            p.stop();
        }
    }

    private void testTheGateNeedsMaterials() {
        Play p = new Play(SCENE);
        try {
            p.start();
            GameObject gate = p.find("East Gate");
            int gx = gate.getGameObject_XPos();
            p.walkOnto(p.find("Gate Lock"));
            boolean shut = gate.getGameObject_XPos() == gx;
            p.moveTo(30 * 32, 15 * 32 + 16);
            p.frames(40);   // the lock's zone fires once per visit
            p.player().GetComponent(InventorySystem.class).add("materials", 3);
            p.walkOnto(p.find("Gate Lock"));
            check(shut && gate.getGameObject_XPos() != gx, "The east gate stays shut until it is repaired with materials");
        } finally {
            p.stop();
        }
    }

    private void testNightFallsAndTheHordeComes() {
        Play p = new Play(SCENE);
        try {
            p.start();
            NightManager night = p.script("Night", NightManager.class);
            night.timeLeft = 0.05f;
            p.frames(5);
            boolean dusk = night.phase == NightManager.PHASE_WARNING;
            night.timeLeft = 0.05f;
            p.frames(5);
            p.frames(120);
            int out = 0;
            for (GameObject z : named(p.scene, "ZombiePool_")) if (z.getGameObject_XPos() != night.hiddenX) out++;
            check(dusk && night.phase == NightManager.PHASE_NIGHT && out > 0,
                "Dusk turns to night and the horde comes (" + out + " zombies out)");
            check(LightSystem.getAmbientLevel() < 0.5f, "The town gets dark at night (" + LightSystem.getAmbientLevel() + ")");
        } finally {
            p.stop();
        }
    }

    private void testTheStoryEndsWithTheHelicopter() {
        Play p = new Play(SCENE);
        try {
            p.start();
            StoryManager story = p.script("Story", StoryManager.class);
            p.walkOnto(p.find("Radio"));
            p.frames(30);
            boolean radio = story.questStage == 1;
            p.walkOnto(p.find("Crashed Team"));
            p.frames(30);
            boolean team = story.questStage == 2;
            p.player().GetComponent(InventorySystem.class).add("materials", 3);
            p.walkOnto(p.find("Gate Lock"));
            p.script("Night", NightManager.class).currentNight = 2;   // the helicopter flies after the first night
            p.walkOnto(p.find("Flare"));
            p.frames(30);
            boolean flare = story.questStage == 3;
            check(radio && team && flare, "The radio, the crashed team and the flare move the story on");
            UIChatBoxComponent box = p.script("Story Box", UIChatBoxComponent.class);
            check(box.fullText.toLowerCase().contains("helicopter"), "The story box sends the player to the helicopter");
            p.walkOnto(p.find("Helipad"));
            p.frames(60 * 6);
            check(p.scene.findGameObject("Play Again") != null, "Boarding the helicopter loads the ending scene");
        } finally {
            p.stop();
        }
    }

    private void testTheEndingCanPlayAgain() {
        Play p = new Play(ENDING);
        try {
            p.frames(5);
            p.clickButton("Play Again");
            p.frames(2);
            check(p.find("Town") != null && p.find("Player") != null, "Play Again on the ending goes back to the town");
        } finally {
            p.stop();
        }
    }

    private void testRStartsTheLevelOver() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.walkOnto(p.find("Crate 1"));
            Scene before = p.scene;
            p.tap(KeyEvent.VK_R);
            p.frames(2);
            MenuController menu = p.script("Menu", MenuController.class);
            check(p.scene != before && !p.find("Crate 1").GetComponent(LootDrop.class).looted,
                "R loads the town again, with its crates full");
            check(menu != null && !menu.isMenuOpen() && !EngineContext.isGamePaused(), "and goes straight back into the game");
            check(p.player().GetComponent(InventorySystem.class).countOf("materials") == 0, "with an empty bag");
        } finally {
            p.stop();
        }
    }

    // ==========================================
    // SECOND PLAYTEST
    // ==========================================

    private void testDyingRespawnsAtTheCamp() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.moveTo(22 * 32 + 16, 15 * 32 + 16);
            GameObject player = p.player();
            HealthSystem h = player.GetComponent(HealthSystem.class);
            h.currentHealth = 1;
            h.TakeDamage(5);
            p.frames(2);
            SurvivalHUDScript hud = p.script("HUD", SurvivalHUDScript.class);
            String banner = hud.bannerText(p.scene);
            SpriteComponent sprite = player.GetComponent(SpriteComponent.class);
            check(h.isDead && banner != null && banner.toLowerCase().contains("you died"),
                "Dying shows a \"You died\" message (" + banner + ")");
            check(!sprite.visible, "The dead player's body is not drawn");
            int x = player.getGameObject_XPos();
            p.key(KeyEvent.VK_A, true);
            p.frames(20);
            p.key(KeyEvent.VK_A, false);
            check(player.getGameObject_XPos() == x, "The dead player can't walk");
            userScripts.RespawnManager rm = p.script("Respawn Altar", userScripts.RespawnManager.class);
            p.frames(Math.round(rm.respawnDelay * 60) + 10);
            check(!h.isDead && h.currentHealth == h.maxHealth && sprite.visible,
                "After " + rm.respawnDelay + " s the player is back, with full health");
            check(Math.abs(player.getGameObject_XPos() - rm.spawnX) <= 2 && Math.abs(player.getGameObject_YPos() - rm.spawnY) <= 2,
                "The player comes back at the camp");
            check(hud.bannerText(p.scene) == null, "The message goes away");
        } finally {
            p.stop();
        }
    }

    private void testZombiesAreSlowerThanTheWalkingPlayer() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.moveTo(22 * 32 + 16, 15 * 32 + 16);
            int px = p.player().getGameObject_XPos();
            p.key(KeyEvent.VK_A, true);
            p.frames(60);
            p.key(KeyEvent.VK_A, false);
            int walked = Math.abs(p.player().getGameObject_XPos() - px);
            p.moveTo(22 * 32 + 16, 15 * 32 + 16);
            GameObject z = p.find("ZombiePool_1");
            PlayerSpawning.moveTo(z, p.player().getGameObject_XPos() + 200, p.player().getGameObject_YPos());
            p.cs.syncColliderPosition(z);
            p.frames(10);
            int zx = z.getGameObject_XPos();
            p.frames(60);
            int zombie = Math.abs(z.getGameObject_XPos() - zx);
            check(zombie > 0 && zombie * 2 <= walked,
                "A zombie moves at most half as fast as the player walks (zombie " + zombie + " px/s, player " + walked + " px/s)");
        } finally {
            p.stop();
        }
    }

    private void testAZombieTakesAWhileToKillYou() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.moveTo(22 * 32 + 16, 15 * 32 + 16);
            HealthSystem h = p.player().GetComponent(HealthSystem.class);
            GameObject z = p.find("ZombiePool_1");
            int seconds = 0;
            for (; seconds < 60 && !h.isDead; seconds++) {
                PlayerSpawning.moveTo(z, p.player().getGameObject_XPos() + 12, p.player().getGameObject_YPos());
                p.cs.syncColliderPosition(z);
                p.frames(60);
            }
            check(seconds >= 20, "One zombie needs at least 20 s to kill a full-health player (took " + seconds + " s)");
        } finally {
            p.stop();
        }
    }

    private void testTheHelicopterOnlyComesAfterTheFirstNight() {
        Play p = new Play(SCENE);
        try {
            p.start();
            NightManager night = p.script("Night", NightManager.class);
            int dayAndNight = night.dayLength + night.warningLength + night.nightLength;
            check(dayAndNight >= 240, "The first day and night last at least 4 minutes (" + dayAndNight + " s)");
            StoryManager story = p.script("Story", StoryManager.class);
            story.SetQuestStage(2);
            p.walkOnto(p.find("Flare"));
            p.frames(30);
            UIChatBoxComponent box = p.script("Story Box", UIChatBoxComponent.class);
            check(story.questStage == 2 && box.fullText.toLowerCase().contains("night"),
                "On the first day the flare is refused: survive the night first (" + box.fullText + ")");
            p.moveTo(30 * 32, 15 * 32 + 16);
            p.frames(60);
            night.currentNight = 2;
            p.walkOnto(p.find("Flare"));
            p.frames(30);
            check(story.questStage == 3, "After the first night the flare calls the helicopter");
        } finally {
            p.stop();
        }
    }

    private void testNightZombiesHeadForTheCamp() {
        Play p = new Play(SCENE);
        try {
            p.start();
            NightManager night = p.script("Night", NightManager.class);
            night.timeLeft = 0.05f;
            p.frames(5);
            night.timeLeft = 0.05f;
            p.frames(5);
            List<GameObject> out = new ArrayList<>();
            for (GameObject z : named(p.scene, "ZombiePool_")) if (z.getGameObject_XPos() != night.hiddenX) out.add(z);
            boolean onMap = true;
            List<Float> before = new ArrayList<>();
            for (GameObject z : out) {
                int x = z.getGameObject_XPos(), y = z.getGameObject_YPos();
                if (x < 0 || y < 0 || x >= 48 * 32 || y >= 32 * 32) onMap = false;
                before.add((float) Math.hypot(x - night.baseX, y - night.baseY));
            }
            check(!out.isEmpty() && onMap, "Night zombies appear on the map (" + out.size() + ")");
            p.frames(60 * 15);
            int closer = 0;
            for (int i = 0; i < out.size(); i++) {
                GameObject z = out.get(i);
                float d = (float) Math.hypot(z.getGameObject_XPos() - night.baseX, z.getGameObject_YPos() - night.baseY);
                if (d < before.get(i) - 100) closer++;
            }
            check(closer * 2 >= out.size(), "Night zombies march on the camp (" + closer + " of " + out.size() + " came 100 px closer in 15 s)");
        } finally {
            p.stop();
        }
    }

    private void testShotsGoWhereYouClick() {
        Play p = new Play(SCENE);
        try {
            p.start();
            p.moveTo(22 * 32 + 16, 15 * 32 + 16);
            p.key(KeyEvent.VK_D, true);
            p.frames(1);
            p.key(KeyEvent.VK_D, false);   // facing right
            p.frames(20);
            GameObject player = p.player();
            int sx = Math.round(p.camera.worldToScreenX(player.getGameObject_XPos()));
            int sy = Math.round(p.camera.worldToScreenY(player.getGameObject_YPos()));
            p.click(sx - 150, sy);          // click to the left of the player
            p.frames(6);
            GameObject flying = null;
            for (GameObject b : named(p.scene, "Bullet ")) if (b.isActive() && b.getGameObject_XPos() > 0) flying = b;
            check(flying != null && flying.getGameObject_XPos() < player.getGameObject_XPos() - 20
                    && Math.abs(flying.getGameObject_YPos() - player.getGameObject_YPos()) < 12,
                "A click shoots toward the click, not the way the player faces");
        } finally {
            p.stop();
        }
    }

    private void testTheHudExplainsItself() {
        Play p = new Play(SCENE);
        try {
            p.start();
            SurvivalHUDScript hud = p.script("HUD", SurvivalHUDScript.class);
            String lines = String.join(" | ", hud.lineTexts(p.scene));
            check(!lines.contains("Wave") && !lines.contains("Spirits") && !lines.contains("Altar"),
                "The HUD has no unexplained Wave, Spirits or Altar counts (" + lines + ")");
            check(lines.toLowerCase().contains("nightfall") && lines.toLowerCase().contains("camp"),
                "The HUD says when night falls and what the fuel and ammo are for (" + lines + ")");
        } finally {
            p.stop();
        }
    }

    /** The title and pause menus cover the middle of the view; the HUD waits until they close. */
    private void testTheHudStaysOffTheMenu() {
        Play p = new Play(SCENE);
        try {
            SurvivalHUDScript hud = p.script("HUD", SurvivalHUDScript.class);
            boolean onMenu = hudDraws(hud, p.scene);
            p.start();
            boolean inGame = hudDraws(hud, p.scene);
            check(!onMenu && inGame, "The HUD is hidden while the menu is open and shows once the game starts (menu "
                + onMenu + ", game " + inGame + ")");
        } finally {
            p.stop();
        }
    }

    private static boolean hudDraws(SurvivalHUDScript hud, Scene scene) {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(768, 432, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        hud.renderScreenSpace(scene, g, 0, 0, 768, 432);
        g.dispose();
        for (int y = 0; y < 432; y++) for (int x = 0; x < 768; x++) {
            if ((img.getRGB(x, y) & 0xFFFFFF) != 0) return true;
        }
        return false;
    }

    private void testTheStoryBoxGetsOutOfTheWay() {
        Play p = new Play(SCENE);
        try {
            p.start();
            GameObject box = p.find("Story Box");
            p.frames(60 * 3);
            boolean shown = box.isActive();
            p.frames(60 * 15);
            boolean hidden = !box.isActive();
            p.walkOnto(p.find("Radio"));
            p.frames(10);
            check(shown && hidden && box.isActive(),
                "The story box shows a message, hides after a while and comes back with the next one");
        } finally {
            p.stop();
        }
    }
}
