package testScripts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import components.PlayerSpawner;
import components.UIColliderComponent;
import demo.DemoGame;
import demo.DemoGem;
import demo.DemoPlayer;
import demo.DemoPortal;
import demo.DemoSlime;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameObject;
import engine.PlayerSpawning;
import engine.Scene;
import engine.SceneUpdater;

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
        results.add("TestDemoGame: " + passed + " passed, " + failed + " failed");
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
}
