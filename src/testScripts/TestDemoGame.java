package testScripts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;

import components.AnimationComponent;
import components.LightComponent;
import components.PlayerSpawner;
import components.SpriteComponent;
import components.TilemapComponent;
import components.UIColliderComponent;
import demo.DemoGame;
import demo.DemoGem;
import demo.DemoPlayer;
import demo.DemoPortal;
import demo.DemoSlime;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.Camera;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.PlayerSpawning;
import engine.Scene;
import engine.GameLoopRunner;
import engine.SceneLoader;
import engine.SceneRenderer;
import engine.SceneUpdater;
import engine.ScriptHooks;
import engine.TextureManager;

/**
 * Rules of the demo game in {@code src/demo} and the shipped demo scene.
 * <p>
 * The demo: collect every gem in a dark cave while avoiding slimes, then
 * reach the portal that opens once all gems are found. Dash with Space,
 * restart with R.
 * </p>
 */
public class TestDemoGame {

    private static final float DT = 1f / 60f;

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
        try {
            runAll();
        } finally {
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
        testCollectingEveryGemOpensThePortal();
        testPortalOnlyWinsWhenOpen();
        testHitsCostHealthAndGrantInvulnerability();
        testLosingAllHealthEndsTheRun();
        testDashIsFasterAndHasACooldown();
        testSlimeChasesANearbyPlayer();
        testSlimeReturnsHomeWhenThePlayerIsFar();
        testRestartPutsEverythingBack();
        testAFrameOfTheEngineCollectsAGem();
        testAFrameOfTheEngineHurtsThePlayerOnSlimeContact();
        testDemoSceneShipsReadyToPlay();
        testDemoIsBuiltFromTilemapAndSpriteSheets();
        testDemoTexturesShipWithTheEngine();
        testDemoScriptsLeaveDrawingToSprites();
        testTilemapWallsBlockThePlayer();
        testCollectedGemDisappearsFromTheFrame();
        testCollectedGemStopsGlowingAndColliding();
        testPressingRRestartsTheLevel();
        testPressingRAfterLosingStartsOver();
        testHoldingRReloadsOnlyOnce();
        testBestTimeSurvivesR();
        testTheReloadedLevelIsReadyBeforeItIsDrawn();
        testAQuickTapOfRRestarts();
    }

    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private void check(boolean condition, String label) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label);
            failed++;
        }
    }

    /** A small world: game controller, player, two gems, a slime and a portal. */
    private static final class World {
        final Scene scene = new Scene();
        final GameObject gameObj = new GameObject(0, 0, "Game");
        final DemoGame game = new DemoGame();
        final GameObject playerObj = new GameObject(100, 100, "Hero");
        final DemoPlayer player = new DemoPlayer();
        final GameObject gemA = new GameObject(300, 100, "Gem A");
        final GameObject gemB = new GameObject(500, 100, "Gem B");
        final GameObject slimeObj = new GameObject(700, 400, "Slime");
        final DemoSlime slime = new DemoSlime();
        final GameObject portalObj = new GameObject(900, 100, "Portal");
        final DemoPortal portal = new DemoPortal();

        World() {
            gameObj.Add_Script(game);
            playerObj.Add_Script(player);
            playerObj.Add_Script(collider(28, 28));
            gemA.Add_Script(new DemoGem());
            gemA.Add_Script(trigger(20, 20));
            gemB.Add_Script(new DemoGem());
            gemB.Add_Script(trigger(20, 20));
            slimeObj.Add_Script(slime);
            slimeObj.Add_Script(trigger(30, 24));
            portalObj.Add_Script(portal);
            portalObj.Add_Script(trigger(48, 48));
            for (GameObject o : new GameObject[] {gameObj, playerObj, gemA, gemB, slimeObj, portalObj}) {
                scene.Add_GameObjects(o);
            }
            game.start(scene);
        }
    }

    private static UIColliderComponent collider(int w, int h) {
        UIColliderComponent c = new UIColliderComponent();
        c.width = w;
        c.height = h;
        c.showDebug = false;
        return c;
    }

    private static UIColliderComponent trigger(int w, int h) {
        UIColliderComponent c = collider(w, h);
        c.isTrigger = true;
        return c;
    }

    // ==========================================
    // GAME RULES
    // ==========================================

    private void testCollectingEveryGemOpensThePortal() {
        World w = new World();
        check(w.game.getGemsTotal() == 2 && w.game.getGemsCollected() == 0,
            "The game counts the scene's gems when it starts");
        check(!w.portal.isOpen(), "The portal starts closed");
        w.gemA.GetComponent(DemoGem.class).collect(w.gemA);
        check(w.game.getGemsCollected() == 1 && !w.gemA.isActive(),
            "A collected gem disappears and counts once");
        w.gemA.GetComponent(DemoGem.class).collect(w.gemA);
        check(w.game.getGemsCollected() == 1, "Collecting the same gem twice counts once");
        w.gemB.GetComponent(DemoGem.class).collect(w.gemB);
        check(w.portal.isOpen(), "Collecting the last gem opens the portal");
    }

    private void testPortalOnlyWinsWhenOpen() {
        World w = new World();
        w.portal.enter(w.portalObj);
        check(w.game.getState() == DemoGame.State.PLAYING, "Touching the closed portal does nothing");
        w.gemA.GetComponent(DemoGem.class).collect(w.gemA);
        w.gemB.GetComponent(DemoGem.class).collect(w.gemB);
        w.portal.enter(w.portalObj);
        check(w.game.getState() == DemoGame.State.WON, "Entering the open portal wins the run");
    }

    private void testHitsCostHealthAndGrantInvulnerability() {
        World w = new World();
        int start = w.player.getHealth();
        check(start == w.player.maxHealth, "The player starts at full health");
        boolean hit = w.player.takeHit(w.playerObj, 0, 100);
        check(hit && w.player.getHealth() == start - 1, "A hit costs one heart");
        check(!w.player.takeHit(w.playerObj, 0, 100) && w.player.getHealth() == start - 1,
            "Right after a hit the player can't be hurt again");
        for (int i = 0; i < 70; i++) w.player.advanceTimers(DT);
        check(w.player.takeHit(w.playerObj, 0, 100) && w.player.getHealth() == start - 2,
            "Once invulnerability wears off, hits land again");
        check(w.player.getKnockbackX() > 0, "A hit from the left knocks the player to the right");
    }

    private void testLosingAllHealthEndsTheRun() {
        World w = new World();
        for (int i = 0; i < w.player.maxHealth; i++) {
            w.player.takeHit(w.playerObj, 0, 0);
            for (int t = 0; t < 70; t++) w.player.advanceTimers(DT);
        }
        check(w.player.getHealth() == 0 && w.game.getState() == DemoGame.State.LOST,
            "Losing the last heart ends the run");
        check(!w.player.takeHit(w.playerObj, 0, 0), "A defeated player takes no more hits");
    }

    private void testDashIsFasterAndHasACooldown() {
        World w = new World();
        check(w.player.tryDash(1, 0), "Space starts a dash");
        check(w.player.currentSpeed() > w.player.speed * 2, "A dash moves much faster than walking");
        check(!w.player.tryDash(1, 0), "A second dash right away is refused");
        check(w.player.getDashCharge() < 1f, "The dash meter empties after a dash");
        for (int i = 0; i < 120; i++) w.player.advanceTimers(DT);
        check(w.player.getDashCharge() >= 1f && w.player.tryDash(0, 1), "The dash recharges");
    }

    private void testSlimeChasesANearbyPlayer() {
        World w = new World();
        w.playerObj.setGameObject_XPos(700 + 120);
        w.playerObj.setGameObject_YPos(400);
        int before = w.slimeObj.getGameObject_XPos();
        for (int i = 0; i < 30; i++) w.slime.think(w.slimeObj, w.playerObj, DT, null);
        check(w.slime.isChasing() && w.slimeObj.getGameObject_XPos() > before,
            "A slime chases a player inside its sight range");
    }

    private void testSlimeReturnsHomeWhenThePlayerIsFar() {
        World w = new World();
        w.slimeObj.setGameObject_XPos(900);
        w.slimeObj.setGameObject_YPos(400);
        w.playerObj.setGameObject_XPos(3000);
        int before = w.slimeObj.getGameObject_XPos();
        for (int i = 0; i < 60; i++) w.slime.think(w.slimeObj, w.playerObj, DT, null);
        check(!w.slime.isChasing() && w.slimeObj.getGameObject_XPos() < before,
            "A slime that lost the player heads back to its home area");
    }

    private void testRestartPutsEverythingBack() {
        World w = new World();
        w.gemA.GetComponent(DemoGem.class).collect(w.gemA);
        w.player.takeHit(w.playerObj, 0, 0);
        w.playerObj.setGameObject_XPos(640);
        w.slimeObj.setGameObject_XPos(10);
        w.game.restart();
        check(w.game.getState() == DemoGame.State.PLAYING && w.game.getGemsCollected() == 0,
            "Restart starts a new run");
        check(w.gemA.isActive(), "Restart brings collected gems back");
        check(w.player.getHealth() == w.player.maxHealth, "Restart heals the player");
        check(w.playerObj.getGameObject_XPos() == 100 && w.slimeObj.getGameObject_XPos() == 700,
            "Restart puts the player and slimes back where they started");
        check(!w.portal.isOpen(), "Restart closes the portal");
    }

    // ==========================================
    // THROUGH THE ENGINE
    // ==========================================

    private void testAFrameOfTheEngineCollectsAGem() {
        World w = new World();
        w.playerObj.setGameObject_XPos(w.gemA.getGameObject_XPos());
        w.playerObj.setGameObject_YPos(w.gemA.getGameObject_YPos());
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, w.scene);
        EngineContext.setDeltaSec(DT);
        SceneUpdater.updateFrame(cs, w.scene);
        SceneUpdater.updateFrame(cs, w.scene);
        check(w.game.getGemsCollected() == 1 && !w.gemA.isActive(),
            "Walking onto a gem collects it during a normal engine frame");
    }

    private void testAFrameOfTheEngineHurtsThePlayerOnSlimeContact() {
        World w = new World();
        w.playerObj.setGameObject_XPos(w.slimeObj.getGameObject_XPos() + 4);
        w.playerObj.setGameObject_YPos(w.slimeObj.getGameObject_YPos());
        CollisionSystem cs = new CollisionSystem();
        EngineContext.initialize(cs, w.scene);
        EngineContext.setDeltaSec(DT);
        SceneUpdater.updateFrame(cs, w.scene);
        SceneUpdater.updateFrame(cs, w.scene);
        check(w.player.getHealth() == w.player.maxHealth - 1,
            "Touching a slime costs a heart during a normal engine frame");
    }

    // ==========================================
    // SHIPPED SCENE
    // ==========================================

    private void testDemoSceneShipsReadyToPlay() {
        File file = new File("scenes/DEMO_scene.json");
        check(file.isFile(), "The demo scene ships at scenes/DEMO_scene.json");
        if (!file.isFile()) return;
        Scene scene = Scene.loadScene(file.getPath());
        check(scene != null, "The demo scene loads");
        if (scene == null) return;
        check(scene.findGameObject("Game") != null
                && scene.findGameObject("Game").GetComponent(DemoGame.class) != null,
            "The demo scene has its game controller");
        int gems = 0, slimes = 0, spawners = 0, portals = 0;
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.GetComponent(DemoGem.class) != null) gems++;
            if (o.GetComponent(DemoSlime.class) != null) slimes++;
            if (o.GetComponent(PlayerSpawner.class) != null) spawners++;
            if (o.GetComponent(DemoPortal.class) != null) portals++;
        }
        check(gems >= 8 && slimes >= 4 && spawners == 1 && portals == 1,
            "The demo scene has gems, slimes, one spawner and one portal (" + gems + " gems, "
                + slimes + " slimes)");
        check(PlayerSpawning.findLocalPlayer(scene) == null,
            "No player is placed in the demo scene; the spawner creates it");
        GameObject player = PlayerSpawning.prepareLocalPlay(scene);
        check(player != null && player.GetComponent(DemoPlayer.class) != null,
            "Pressing Play creates the player from the demo prefab");
    }

    // ==========================================
    // THE SHIPPED SCENE, PLAYED THROUGH THE ENGINE
    // ==========================================

    private static final String SCENE = "scenes/DEMO_scene.json";

    /**
     * The shipped scene after pressing Play, driven by real game loop ticks
     * and key events. A reload swaps in a new scene, player and game.
     */
    private static final class Play {
        Scene scene = Scene.loadScene(SCENE);
        final CollisionSystem cs = new CollisionSystem();
        final InputManager input = new InputManager();
        final Camera camera = new Camera(768, 432);
        final javax.swing.JPanel keySource = new javax.swing.JPanel();
        GameObject playerObj;
        DemoGame game;

        Play() {
            SceneLoader.reset();
            playerObj = PlayerSpawning.prepareLocalPlay(scene);
            EngineContext.initialize(cs, scene);
            EngineContext.setDeltaSec(DT);
            InputManager.setCurrent(input);
            Camera.setCurrent(camera);
            LightSystem.setCollisionSystem(cs);
            frames(2);
        }

        DemoPlayer player() { return playerObj.GetComponent(DemoPlayer.class); }

        void frames(int n) {
            for (int i = 0; i < n; i++) {
                scene = GameLoopRunner.tick(DT, camera, cs, scene, input);
                game = scene.findGameObject("Game").GetComponent(DemoGame.class);
                if (game.getPlayerObject() != null) playerObj = game.getPlayerObject();
            }
        }

        void key(int code, boolean down) {
            KeyEvent e = new KeyEvent(keySource, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
            if (down) input.keyPressed(e); else input.keyReleased(e);
        }

        void tap(int code) {
            key(code, true);
            frames(1);
            key(code, false);
            frames(1);
        }

        void walkOnto(GameObject target) {
            PlayerSpawning.moveTo(playerObj, target.getGameObject_XPos(), target.getGameObject_YPos());
            cs.syncColliderPosition(playerObj);
            frames(2);
        }

        /** Lights that took part in drawing one frame. */
        int litLights() {
            LightSystem.clearLights();
            draw(scene, 0, 0, 64, 64);
            int n = LightSystem.getRegisteredLightCount();
            LightSystem.clearLights();
            return n;
        }

        void stop() {
            SceneLoader.reset();
            ScriptHooks.notifyPlayStopped(scene);
            InputManager.setCurrent(null);
            LightSystem.clearLights();
            LightSystem.setCollisionSystem(null);
        }
    }

    /** Draws the world rectangle (x, y, w, h) of a scene, without lighting or particles. */
    private static BufferedImage draw(Scene scene, int x, int y, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.translate(-x, -y);
            SceneRenderer.renderScene(g, null, scene, new ArrayList<>(), false, w, h);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static boolean samePixels(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
            }
        }
        return true;
    }

    private static List<GameObject> withScript(Scene scene, Class<? extends engine.ScriptObject> type) {
        List<GameObject> out = new ArrayList<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.GetComponent(type) != null) out.add(o);
        }
        return out;
    }

    private static boolean animated(GameObject o, String... clips) {
        SpriteComponent sprite = o.GetComponent(SpriteComponent.class);
        AnimationComponent anim = o.GetComponent(AnimationComponent.class);
        if (sprite == null || anim == null || sprite.texturePath == null
            || !sprite.texturePath.startsWith("demo/")) return false;
        for (String clip : clips) {
            if (anim.getClip(clip) == null) return false;
        }
        return true;
    }

    private void testDemoIsBuiltFromTilemapAndSpriteSheets() {
        Scene scene = Scene.loadScene(SCENE);
        if (scene == null) { check(false, "The demo scene loads"); return; }
        List<GameObject> maps = withScript(scene, TilemapComponent.class);
        check(maps.size() == 1, "The cave's floor and walls are one TilemapComponent (" + maps.size() + ")");
        if (maps.size() == 1) {
            TilemapComponent map = maps.get(0).GetComponent(TilemapComponent.class);
            map.loadTilemap(map.tilemapFilePath);
            check(map.tilemapLayeredData != null && map.tilemapLayeredData.layers.size() >= 2,
                "The tilemap has separate floor and wall layers");
            boolean walls = false;
            if (map.tilemapLayeredData != null) {
                for (engine.TilemapLayeredData.Layer layer : map.tilemapLayeredData.layers) {
                    if (layer.hasCollision) walls = true;
                }
            }
            check(walls, "The wall layer is marked solid");
            DemoGame game = scene.findGameObject("Game").GetComponent(DemoGame.class);
            check(map.getMapPixelWidth() >= game.worldWidth && map.getMapPixelHeight() >= game.worldHeight,
                "The tilemap covers the whole level");
        }
        boolean gems = !withScript(scene, DemoGem.class).isEmpty();
        for (GameObject o : withScript(scene, DemoGem.class)) gems &= animated(o, "spin");
        check(gems, "Gems are sprites with a spin animation");
        boolean slimes = !withScript(scene, DemoSlime.class).isEmpty();
        for (GameObject o : withScript(scene, DemoSlime.class)) slimes &= animated(o, "hop", "chase");
        check(slimes, "Slimes are sprites with hop and chase animations");
        boolean portal = !withScript(scene, DemoPortal.class).isEmpty();
        for (GameObject o : withScript(scene, DemoPortal.class)) portal &= animated(o, "closed", "open");
        check(portal, "The portal is a sprite with closed and open animations");
        int torches = 0;
        boolean torchSprites = true;
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.Get_GameObjectName().startsWith("Torch")) {
                torches++;
                torchSprites &= animated(o, "burn") && o.GetComponent(LightComponent.class) != null;
            }
        }
        check(torches >= 8 && torchSprites, "Torches are animated sprites with a light (" + torches + ")");
        GameObject hero = PlayerSpawning.prepareLocalPlay(scene);
        check(hero != null && animated(hero, "idle", "walk", "dash"),
            "The hero prefab is a sprite with idle, walk and dash animations");
    }

    private void testDemoTexturesShipWithTheEngine() {
        Scene scene = Scene.loadScene(SCENE);
        if (scene == null) return;
        PlayerSpawning.prepareLocalPlay(scene);
        java.util.Set<String> textures = new java.util.TreeSet<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            SpriteComponent sprite = o.GetComponent(SpriteComponent.class);
            if (sprite != null) textures.add(sprite.texturePath);
        }
        boolean allLoad = !textures.isEmpty();
        for (String t : textures) {
            allLoad &= new File("assets/textures/" + t).isFile() && TextureManager.getOrLoadTexture(t) != null;
        }
        check(allLoad, "Every demo texture is in assets/textures and loads " + textures);
        TilemapComponent map = withScript(scene, TilemapComponent.class).isEmpty() ? null
            : withScript(scene, TilemapComponent.class).get(0).GetComponent(TilemapComponent.class);
        boolean tilesets = map != null;
        if (map != null) {
            map.loadTilemap(map.tilemapFilePath);
            if (map.tilemapLayeredData == null) tilesets = false;
            else for (engine.TilemapLayeredData.Layer layer : map.tilemapLayeredData.layers) {
                tilesets &= new File("assets/textures/" + layer.tileSetTexturePath).isFile();
            }
        }
        check(tilesets, "The tilemap's tilesets are in assets/textures");
        String ignore = "";
        try {
            ignore = new String(java.nio.file.Files.readAllBytes(new File(".gitignore").toPath()));
        } catch (java.io.IOException e) {
            // no .gitignore: nothing is ignored
        }
        check(ignore.isEmpty() || (ignore.contains("!assets/textures/demo/") && ignore.contains("!assets/tilemap_configs/ember_cave.json")),
            "The demo's images and tilemap are not git-ignored");
    }

    private void testDemoScriptsLeaveDrawingToSprites() {
        Scene scene = Scene.loadScene(SCENE);
        if (scene == null) return;
        GameObject hero = PlayerSpawning.prepareLocalPlay(scene);
        boolean ok = true;
        StringBuilder drew = new StringBuilder();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            SpriteComponent sprite = o.GetComponent(SpriteComponent.class);
            boolean demoScript = o.GetComponent(DemoGem.class) != null || o.GetComponent(DemoSlime.class) != null
                || o.GetComponent(DemoPortal.class) != null || o == hero;
            if (sprite == null || !demoScript) continue;
            sprite.visible = false;
            Scene alone = new Scene();
            GameObject copy = o;
            alone.Add_GameObjects(copy);
            BufferedImage img = draw(alone, o.getGameObject_XPos() - 48, o.getGameObject_YPos() - 48, 160, 160);
            boolean empty = true;
            for (int y = 0; y < img.getHeight() && empty; y++) {
                for (int x = 0; x < img.getWidth() && empty; x++) {
                    if ((img.getRGB(x, y) >>> 24) != 0) empty = false;
                }
            }
            if (!empty) { ok = false; drew.append(o.Get_GameObjectName()).append(' '); }
        }
        LightSystem.clearLights();
        check(ok, "The hero, gems, slimes and portal are drawn only by their sprites " + drew.toString().trim());
    }

    private void testTilemapWallsBlockThePlayer() {
        Play p = new Play();
        try {
            List<GameObject> maps = withScript(p.scene, TilemapComponent.class);
            if (maps.isEmpty()) {
                check(false, "Walking into the cave wall stops at the wall (no tilemap)");
                return;
            }
            int tile = maps.get(0).GetComponent(TilemapComponent.class).getTileWidth();
            PlayerSpawning.moveTo(p.playerObj, tile + 4, p.playerObj.getGameObject_YPos());
            p.cs.syncColliderPosition(p.playerObj);
            p.key(KeyEvent.VK_LEFT, true);
            p.frames(40);
            p.key(KeyEvent.VK_LEFT, false);
            check(p.playerObj.getGameObject_XPos() >= tile,
                "Walking into the cave wall stops at the wall (x=" + p.playerObj.getGameObject_XPos() + ")");
        } finally {
            p.stop();
        }
    }

    private void testCollectedGemDisappearsFromTheFrame() {
        Play p = new Play();
        try {
            GameObject gem = p.scene.findGameObject("Gem 1");
            int gx = gem.getGameObject_XPos() - 24, gy = gem.getGameObject_YPos() - 24;
            p.walkOnto(gem);
            PlayerSpawning.moveTo(p.playerObj, 3000, 3000);
            check(p.game.getGemsCollected() == 1, "Walking onto a gem in a real frame collects it");
            BufferedImage after = draw(p.scene, gx, gy, 72, 72);
            Scene without = Scene.loadScene(SCENE);
            without.remove_GameObject(without.findGameObject("Gem 1"));
            BufferedImage expected = draw(without, gx, gy, 72, 72);
            check(samePixels(after, expected),
                "A collected gem is gone from the picture, exactly as if it had never been placed");
        } finally {
            p.stop();
        }
    }

    private void testCollectedGemStopsGlowingAndColliding() {
        Play p = new Play();
        try {
            int lightsBefore = p.litLights();
            GameObject gem = p.scene.findGameObject("Gem 2");
            p.walkOnto(gem);
            check(p.litLights() == lightsBefore - 1, "A collected gem's glow goes out");
            check(!p.cs.getOverlapping(p.playerObj).contains(gem),
                "A collected gem no longer collides with anything");
        } finally {
            p.stop();
        }
    }

    private void testPressingRRestartsTheLevel() {
        Play p = new Play();
        try {
            int lightsAtStart = p.litLights();
            int startX = p.playerObj.getGameObject_XPos(), startY = p.playerObj.getGameObject_YPos();
            GameObject slime = p.scene.findGameObject("Slime 1");
            int slimeX = slime.getGameObject_XPos(), slimeY = slime.getGameObject_YPos();
            p.walkOnto(p.scene.findGameObject("Gem 1"));
            p.walkOnto(p.scene.findGameObject("Gem 2"));
            p.player().takeHit(p.playerObj, 0, 0);
            slime.setGameObject_XPos(slimeX + 90);
            PlayerSpawning.moveTo(p.playerObj, 900, 600);
            check(p.game.getGemsCollected() == 2 && p.litLights() == lightsAtStart - 2,
                "Before R: two gems taken and their glow gone");
            Scene played = p.scene;

            p.tap(KeyEvent.VK_R);

            check(p.scene != played, "R loads the level again (a new scene, read from its file)");
            check(SCENE.equals(p.scene.getFilePath()) && EngineContext.getActiveScene() == p.scene,
                "The reloaded level is the shipped scene, and the engine plays it");
            check(p.game.getGemsCollected() == 0 && p.game.getState() == DemoGame.State.PLAYING,
                "R starts the run over");
            GameObject gem1 = p.scene.findGameObject("Gem 1"), gem2 = p.scene.findGameObject("Gem 2");
            check(gem1.isActiveInHierarchy() && gem2.isActiveInHierarchy() && p.litLights() == lightsAtStart,
                "R puts the collected gems back, glowing");
            BufferedImage back = draw(p.scene, gem1.getGameObject_XPos() - 8, gem1.getGameObject_YPos() - 8, 40, 40);
            Scene without = Scene.loadScene(SCENE);
            without.remove_GameObject(without.findGameObject("Gem 1"));
            check(!samePixels(back, draw(without, gem1.getGameObject_XPos() - 8, gem1.getGameObject_YPos() - 8, 40, 40)),
                "R makes the gem visible again");
            check(p.playerObj != null && p.scene.getAllGameObjectsFlat().contains(p.playerObj)
                    && p.player().getHealth() == p.player().maxHealth,
                "R spawns a fresh hero with full health");
            int px = p.playerObj.getGameObject_XPos(), py = p.playerObj.getGameObject_YPos();
            check(Math.abs(px - startX) <= 4 && Math.abs(py - startY) <= 4,
                "R puts the hero back at the start (" + px + "," + py + ")");
            GameObject newSlime = p.scene.findGameObject("Slime 1");
            check(Math.abs(newSlime.getGameObject_XPos() - slimeX) <= 6 && Math.abs(newSlime.getGameObject_YPos() - slimeY) <= 6,
                "R sends the slimes home");
            check(countPlayers(p.scene) == 1, "The reloaded level has exactly one hero");
        } finally {
            p.stop();
        }
    }

    private void testPressingRAfterLosingStartsOver() {
        Play p = new Play();
        try {
            for (int i = 0; i < p.player().maxHealth; i++) {
                p.player().takeHit(p.playerObj, 0, 0);
                for (int t = 0; t < 80; t++) p.player().advanceTimers(DT);
            }
            check(p.game.getState() == DemoGame.State.LOST, "Losing every heart ends the run");
            Scene played = p.scene;
            p.tap(KeyEvent.VK_R);
            check(p.scene != played && p.game.getState() == DemoGame.State.PLAYING
                    && p.player().getHealth() == p.player().maxHealth,
                "R after losing loads the level again for a fresh run");
        } finally {
            p.stop();
        }
    }

    private void testHoldingRReloadsOnlyOnce() {
        Play p = new Play();
        try {
            p.key(KeyEvent.VK_R, true);
            p.frames(1);
            Scene first = p.scene;
            p.frames(5);
            check(p.scene == first, "Holding R down reloads the level once, not every frame");
            p.key(KeyEvent.VK_R, false);
            p.frames(1);
        } finally {
            p.stop();
        }
    }

    private void testBestTimeSurvivesR() {
        Play p = new Play();
        try {
            for (GameObject gem : withScript(p.scene, DemoGem.class)) p.walkOnto(gem);
            p.walkOnto(withScript(p.scene, DemoPortal.class).get(0));
            check(p.game.getState() == DemoGame.State.WON, "Taking every gem to the open portal wins");
            float best = p.game.getBestTime();
            p.tap(KeyEvent.VK_R);
            check(best >= 0 && p.game.getBestTime() == best, "The best time is still there after R reloads the level");
        } finally {
            p.stop();
        }
    }

    private void testTheReloadedLevelIsReadyBeforeItIsDrawn() {
        Play p = new Play();
        try {
            Scene played = p.scene;
            LightSystem.setAmbientLevel(1.0f);
            p.key(KeyEvent.VK_R, true);
            p.frames(1);
            // No further frame has run: this is what the next drawn frame shows
            check(p.scene != played && LightSystem.getAmbientLevel() == p.game.caveLight,
                "The reloaded cave is dark from its first drawn frame (no bright flash)");
            check(p.game.getGemsTotal() == withScript(p.scene, DemoGem.class).size(),
                "The reloaded run counts its gems from its first drawn frame");
            p.key(KeyEvent.VK_R, false);
        } finally {
            p.stop();
        }
    }

    private void testAQuickTapOfRRestarts() {
        Play p = new Play();
        try {
            Scene played = p.scene;
            // A touch keyboard sends the press and release together, between two frames
            p.key(KeyEvent.VK_R, true);
            p.key(KeyEvent.VK_R, false);
            p.frames(2);
            check(p.scene != played && p.game.getState() == DemoGame.State.PLAYING,
                "A quick tap of R, pressed and released between two frames, restarts the level");
        } finally {
            p.stop();
        }
    }

    private static int countPlayers(Scene scene) {
        return withScript(scene, DemoPlayer.class).size();
    }
}
