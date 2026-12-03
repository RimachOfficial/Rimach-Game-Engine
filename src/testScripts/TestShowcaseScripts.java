package testScripts;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import components.AnimationComponent;
import components.CameraFollowComponent;
import components.ParticleEffectComponent;
import components.SFXPlayerComponent;
import components.SpriteComponent;
import components.UIButtonComponent;
import components.UIChatBoxComponent;
import components.UIColliderComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.SceneLoader;
import engine.SceneRenderer;
import engine.ScriptObject;
import userScripts.BulletController;
import userScripts.EnemyAI;
import userScripts.ExtractionManager;
import userScripts.HealthSystem;
import userScripts.InventorySystem;
import userScripts.LootDrop;
import userScripts.MenuController;
import userScripts.NightManager;
import userScripts.PlayerController;
import userScripts.RespawnManager;
import userScripts.SceneSwitcher;
import userScripts.StoryManager;
import userScripts.SurvivalHUDScript;
import userScripts.TriggerZone;
import userScripts.UpgradePoint;

/**
 * The userScripts the showcase demo is built from, working in a standalone
 * game (no networking). Each test drives real game loop ticks and input.
 */
public class TestShowcaseScripts {

    private static final float DT = 1f / 60f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    private final javax.swing.JPanel source = new javax.swing.JPanel();
    private File tmp;

    public void run() {
        results.add("=== TestShowcaseScripts ===");
        tmp = new File(System.getProperty("java.io.tmpdir"), "showcase_" + System.nanoTime());
        tmp.mkdirs();
        String scriptDir = engine.ScriptObjectAdapter.getScriptClassDir();
        engine.ScriptObjectAdapter.setScriptClassDir("");
        try {
            guard("testPlayerAnimatesAndFacesTheWayItWalks", this::testPlayerAnimatesAndFacesTheWayItWalks);
            guard("testPlayerShootsFromAPool", this::testPlayerShootsFromAPool);
            guard("testBulletsHitTargetsButNotTheShooter", this::testBulletsHitTargetsButNotTheShooter);
            guard("testBulletsReturnToThePool", this::testBulletsReturnToThePool);
            guard("testADeadPlayerCannotMoveOrShoot", this::testADeadPlayerCannotMoveOrShoot);
            guard("testEscTogglesTheMenuOncePerPress", this::testEscTogglesTheMenuOncePerPress);
            guard("testTheMenuPausesTheGame", this::testTheMenuPausesTheGame);
            guard("testMenuButtonsStartAndResume", this::testMenuButtonsStartAndResume);
            guard("testTheMenuCanOpenAtStart", this::testTheMenuCanOpenAtStart);
            guard("testLootIsTakenOnceWithSoundAndParticles", this::testLootIsTakenOnceWithSoundAndParticles);
            guard("testLootCanDisappearWhenTaken", this::testLootCanDisappearWhenTaken);
            guard("testStoryStagesSpeakThroughTheChatBox", this::testStoryStagesSpeakThroughTheChatBox);
            guard("testChatBoxTypesOutWhatItIsTold", this::testChatBoxTypesOutWhatItIsTold);
            guard("testRepairingAnUpgradePlaysItsClip", this::testRepairingAnUpgradePlaysItsClip);
            guard("testDebugDrawingCanBeSwitchedOff", this::testDebugDrawingCanBeSwitchedOff);
            guard("testRespawnWorksWithoutNetworking", this::testRespawnWorksWithoutNetworking);
            guard("testZombiesFaceTheWayTheyWalk", this::testZombiesFaceTheWayTheyWalk);
            guard("testExtractionLoadsTheEndingScene", this::testExtractionLoadsTheEndingScene);
            guard("testSceneSwitcherLoadsThroughTheGameLoop", this::testSceneSwitcherLoadsThroughTheGameLoop);
            guard("testSceneSwitcherButton", this::testSceneSwitcherButton);
            guard("testNightWaveSizeComesFromTheScene", this::testNightWaveSizeComesFromTheScene);
            guard("testAShotPlaysTheGunSoundAndMuzzleFlash", this::testAShotPlaysTheGunSoundAndMuzzleFlash);
            guard("testRRestartsTheLevel", this::testRRestartsTheLevel);
            guard("testHudShowsWhatThePlayerCarries", this::testHudShowsWhatThePlayerCarries);
            guard("testADeadZombieStopsChasing", this::testADeadZombieStopsChasing);
            guard("testDeadZombiesAreClearedByDayToo", this::testDeadZombiesAreClearedByDayToo);
            guard("testTheCameraStaysInsideTheLevel", this::testTheCameraStaysInsideTheLevel);
            guard("testGettingHurtCanShakeTheScreen", this::testGettingHurtCanShakeTheScreen);
            guard("testRestartSkipsTheMainMenu", this::testRestartSkipsTheMainMenu);
            guard("testAReferenceToAComponentOnTheSameObjectIsKept", this::testAReferenceToAComponentOnTheSameObjectIsKept);
            guard("testAPointBlankShotHits", this::testAPointBlankShotHits);
            guard("testTheStandaloneGameUsesItsOwnScripts", this::testTheStandaloneGameUsesItsOwnScripts);
            guard("testANewSceneStartsInDaylight", this::testANewSceneStartsInDaylight);
        } finally {
            EngineContext.setGamePaused(false);
            SceneLoader.reset();
            InputManager.setCurrent(null);
            EnemyAI.clearAll();
            engine.ScriptObjectAdapter.setScriptClassDir(scriptDir);
            File[] files = tmp.listFiles();
            if (files != null) for (File f : files) f.delete();
            tmp.delete();
        }
        results.add("TestShowcaseScripts: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() {
        return results;
    }

    /** Runs one test; an exception fails it instead of stopping the class. */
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

    private final class Game {
        Scene scene = new Scene();
        final CollisionSystem cs = new CollisionSystem();
        final Camera camera = new Camera(320, 180);
        final InputManager input = new InputManager();

        Game() {
            SceneLoader.reset();
            EngineContext.setGamePaused(false);
            EngineContext.initialize(cs, scene);
            EngineContext.setDeltaSec(DT);
            Camera.setCurrent(camera);
            InputManager.setCurrent(input);
        }

        GameObject add(String name, int x, int y, ScriptObject... scripts) {
            GameObject o = new GameObject(x, y, name);
            for (ScriptObject s : scripts) o.Add_Script(s);
            scene.Add_GameObjects(o);
            return o;
        }

        void frames(int n) {
            for (int i = 0; i < n; i++) scene = GameLoopRunner.tick(DT, camera, cs, scene, input);
        }

        void key(int code, boolean down) {
            KeyEvent e = new KeyEvent(source, down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, 0, 0, code, KeyEvent.CHAR_UNDEFINED);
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
        }

        void end() {
            EngineContext.setGamePaused(false);
            SceneLoader.reset();
            EnemyAI.clearAll();
        }
    }

    private static UIColliderComponent collider(int w, int h) {
        UIColliderComponent c = new UIColliderComponent();
        c.width = w;
        c.height = h;
        c.offsetX = -w / 2;
        c.offsetY = -h / 2;
        c.showDebug = false;
        return c;
    }

    private static AnimationComponent clips(String... names) {
        AnimationComponent a = new AnimationComponent();
        int row = 0;
        for (String n : names) a.addClipFromGrid(n, 0, row++, 2, 16, 16, 0.1f, true);
        return a;
    }

    /** Places sleeping bullets in the scene for the player's gun pool, as the demo scene does. */
    private static void bullets(Game g, int count) {
        for (int i = 1; i <= count; i++) {
            BulletController bc = new BulletController();
            bc.speed = 6;
            bc.damage = 25;
            bc.lifetime = 1.0f;
            bc.showDebug = false;
            GameObject b = g.add("Bullet " + i, -500, -500, collider(6, 6), bc);
            b.setActive(false);
        }
    }

    private GameObject player(Game g, int x, int y) {
        PlayerController pc = new PlayerController();
        pc.showLabel = false;
        pc.bulletPrefix = "Bullet";
        pc.bulletTarget = "Zombie";
        bullets(g, 3);
        HealthSystem hs = new HealthSystem();
        hs.maxHealth = 100;
        SpriteComponent sprite = new SpriteComponent();
        return g.add("Player", x, y, collider(20, 20), pc, hs, new InventorySystem(), sprite, clips("idle", "walk"));
    }

    private static List<GameObject> named(Scene scene, String prefix) {
        List<GameObject> out = new ArrayList<>();
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            if (o.Get_GameObjectName().startsWith(prefix)) out.add(o);
        }
        return out;
    }

    // ==========================================
    // PLAYER + BULLETS
    // ==========================================

    private void testPlayerAnimatesAndFacesTheWayItWalks() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            g.frames(2);
            AnimationComponent anim = p.GetComponent(AnimationComponent.class);
            check("idle".equals(anim.currentClip), "Standing still plays the idle clip (" + anim.currentClip + ")");
            g.key(KeyEvent.VK_A, true);
            g.frames(3);
            check("walk".equals(anim.currentClip) && p.GetComponent(SpriteComponent.class).flipX,
                "Walking left plays the walk clip and faces left");
            g.key(KeyEvent.VK_A, false);
            g.key(KeyEvent.VK_D, true);
            g.frames(3);
            g.key(KeyEvent.VK_D, false);
            check(!p.GetComponent(SpriteComponent.class).flipX, "Walking right faces right");
            g.frames(2);
            check("idle".equals(anim.currentClip), "Stopping goes back to idle");
        } finally {
            g.end();
        }
    }

    private void testPlayerShootsFromAPool() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            g.frames(2);
            List<GameObject> pool = named(g.scene, "Bullet");
            boolean allAsleep = pool.size() == 3;
            for (GameObject b : pool) allAsleep &= !b.isActive();
            check(allAsleep, "The gun's pool holds the sleeping bullets placed in the scene (" + pool.size() + ")");
            g.tap(KeyEvent.VK_SPACE);
            int awake = 0;
            GameObject shot = null;
            for (GameObject b : named(g.scene, "Bullet")) if (b.isActive()) { awake++; shot = b; }
            check(awake == 1, "Space fires one bullet from the pool");
            if (shot == null) return;
            int x0 = shot.getGameObject_XPos();
            g.frames(3);
            check(shot.getGameObject_XPos() > x0, "The bullet flies the way the player faces (right at first)");
            g.frames(30);
            g.tap(KeyEvent.VK_SPACE);
            g.tap(KeyEvent.VK_SPACE);
            g.tap(KeyEvent.VK_SPACE);
            g.tap(KeyEvent.VK_SPACE);
            int active = 0;
            for (GameObject b : named(g.scene, "Bullet")) if (b.isActive()) active++;
            check(named(g.scene, "Bullet").size() == 3 && active >= 1,
                "Firing more than the pool holds reuses bullets instead of making new ones");
        } finally {
            g.end();
        }
    }

    private void testBulletsHitTargetsButNotTheShooter() {
        Game g = new Game();
        try {
            player(g, 100, 100);
            HealthSystem zh = new HealthSystem();
            zh.maxHealth = 100;
            zh.invincibilityDuration = 0f;
            GameObject z = g.add("Zombie 1", 170, 100, collider(20, 20), zh);
            g.frames(2);
            g.tap(KeyEvent.VK_SPACE);
            g.frames(20);
            check(zh.currentHealth == 75, "A bullet hurts the target it hits (" + zh.currentHealth + ")");
            boolean asleep = true;
            for (GameObject b : named(g.scene, "Bullet")) asleep &= !b.isActive();
            check(asleep, "The bullet goes back to the pool after the hit, not stopped by its shooter");
        } finally {
            g.end();
        }
    }

    private void testBulletsReturnToThePool() {
        Game g = new Game();
        try {
            player(g, 100, 100);
            g.frames(2);
            g.tap(KeyEvent.VK_SPACE);
            g.frames(90); // lifetime 1 s
            boolean asleep = true;
            for (GameObject b : named(g.scene, "Bullet")) asleep &= !b.isActive();
            check(asleep, "A bullet that hits nothing goes back to sleep after its lifetime");
        } finally {
            g.end();
        }
    }

    private void testADeadPlayerCannotMoveOrShoot() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            g.frames(2);
            p.GetComponent(HealthSystem.class).TakeDamage(1000);
            g.key(KeyEvent.VK_D, true);
            g.frames(5);
            g.key(KeyEvent.VK_D, false);
            g.tap(KeyEvent.VK_SPACE);
            boolean noShot = true;
            for (GameObject b : named(g.scene, "Bullet")) noShot &= !b.isActive();
            check(p.getGameObject_XPos() == 100 && noShot, "A dead player can't move or shoot");
        } finally {
            g.end();
        }
    }

    // ==========================================
    // MENU
    // ==========================================

    private MenuController menu(Game g, boolean openOnStart) {
        UIButtonComponent start = new UIButtonComponent();
        start.screenSpace = true;
        start.width = 100;
        start.height = 30;
        UIButtonComponent quit = new UIButtonComponent();
        quit.screenSpace = true;
        quit.width = 100;
        quit.height = 30;
        MenuController m = new MenuController();
        m.startButton = start;
        m.quitButton = quit;
        m.openOnStart = openOnStart;
        m.showDebug = false;
        GameObject root = g.add("Menu", 0, 0, m);
        GameObject sb = new GameObject(100, 60, "Start Button");
        sb.Add_Script(start);
        GameObject qb = new GameObject(100, 100, "Quit Button");
        qb.Add_Script(quit);
        g.scene.Add_GameObjects(sb, root);
        g.scene.Add_GameObjects(qb, root);
        return m;
    }

    private void testEscTogglesTheMenuOncePerPress() {
        Game g = new Game();
        try {
            MenuController m = menu(g, false);
            g.frames(2);
            m.gameStarted = true;
            g.key(KeyEvent.VK_ESCAPE, true);
            g.frames(6);
            check(m.isMenuOpen(), "Holding Esc opens the menu and it stays open");
            g.key(KeyEvent.VK_ESCAPE, false);
            g.tap(KeyEvent.VK_ESCAPE);
            check(!m.isMenuOpen(), "A second press of Esc closes it");
        } finally {
            g.end();
        }
    }

    private void testTheMenuPausesTheGame() {
        Game g = new Game();
        try {
            MenuController m = menu(g, false);
            GameObject p = player(g, 100, 100);
            g.frames(2);
            m.gameStarted = true;
            g.tap(KeyEvent.VK_ESCAPE);
            g.key(KeyEvent.VK_D, true);
            g.frames(5);
            int whileOpen = p.getGameObject_XPos();
            g.key(KeyEvent.VK_D, false);
            check(EngineContext.isGamePaused() && whileOpen == 100, "An open menu pauses the game");
            g.tap(KeyEvent.VK_ESCAPE);
            check(!EngineContext.isGamePaused(), "Closing it resumes the game");
        } finally {
            g.end();
        }
    }

    private void testMenuButtonsStartAndResume() {
        Game g = new Game();
        try {
            MenuController m = menu(g, true);
            g.frames(2);
            check(m.isMenuOpen() && g.scene.findGameObject("Start Button").isActive(),
                "The main menu shows its buttons");
            g.click(120, 70);
            g.frames(1);
            check(!m.isMenuOpen() && m.gameStarted && !EngineContext.isGamePaused(),
                "Clicking Start starts the game and hides the menu");
            check(!g.scene.findGameObject("Start Button").isActive(), "The buttons are hidden with the menu");
            g.tap(KeyEvent.VK_ESCAPE);
            g.click(120, 70);
            g.frames(1);
            check(!m.isMenuOpen() && !EngineContext.isGamePaused(), "Clicking it again resumes from the pause menu");
        } finally {
            g.end();
        }
    }

    private void testTheMenuCanOpenAtStart() {
        Game g = new Game();
        try {
            MenuController m = menu(g, true);
            GameObject p = player(g, 100, 100);
            g.key(KeyEvent.VK_D, true);
            g.frames(5);
            g.key(KeyEvent.VK_D, false);
            check(m.isMenuOpen() && EngineContext.isGamePaused() && p.getGameObject_XPos() == 100,
                "A main menu opens when play starts, with the game paused behind it");
        } finally {
            g.end();
        }
    }

    // ==========================================
    // LOOT, STORY, UPGRADES
    // ==========================================

    /** Counts the sounds it is asked to play. */
    private static final class CountingSfx extends SFXPlayerComponent {
        int plays;
        @Override public void EarlyUpdate(GameObject parent) {
            if (trigger) plays++;
            super.EarlyUpdate(parent);
        }
    }

    /** Counts the bursts it is asked to emit. */
    private static final class CountingParticles extends ParticleEffectComponent {
        int bursts;
        @Override public void emitBurst(GameObject parent) { bursts++; }
    }

    private GameObject crate(Game g, String name, int x, int y, boolean remove) {
        TriggerZone tz = new TriggerZone();
        tz.zoneId = name;
        tz.radius = 30;
        tz.showDebug = false;
        LootDrop ld = new LootDrop();
        ld.zoneId = name;
        ld.itemId = "food";
        ld.quantity = 2;
        ld.removeWhenLooted = remove;
        ld.showDebug = false;
        SFXPlayerComponent sfx = new CountingSfx();
        ParticleEffectComponent fx = new CountingParticles();
        GameObject c = g.add(name, x, y, tz, ld, sfx, fx);
        tz.notifyManagerObject = name;
        return c;
    }

    private void testLootIsTakenOnceWithSoundAndParticles() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            GameObject c = crate(g, "Crate", 300, 100, false);
            g.frames(2);
            p.setGameObject_XPos(300);
            g.frames(2);
            InventorySystem inv = p.GetComponent(InventorySystem.class);
            check(inv.countOf("food") == 2, "Walking onto a loot crate puts its items in the inventory");
            check(c.GetComponent(LootDrop.class).timesLooted == 1 && c.GetComponent(LootDrop.class).looted,
                "It is looted once");
            check(((CountingSfx) c.GetComponent(SFXPlayerComponent.class)).plays == 1
                    && ((CountingParticles) c.GetComponent(ParticleEffectComponent.class)).bursts == 1,
                "Looting plays the crate's sound and particles once");
            p.setGameObject_XPos(100);
            g.frames(40);
            p.setGameObject_XPos(300);
            g.frames(2);
            check(inv.countOf("food") == 2, "An emptied crate gives nothing more");
        } finally {
            g.end();
        }
    }

    private void testLootCanDisappearWhenTaken() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            GameObject c = crate(g, "Pickup", 300, 100, true);
            g.frames(2);
            p.setGameObject_XPos(300);
            g.frames(2);
            check(!c.isActive(), "A pickup set to disappear is switched off once taken");
        } finally {
            g.end();
        }
    }

    private void testStoryStagesSpeakThroughTheChatBox() {
        Game g = new Game();
        try {
            UIChatBoxComponent box = new UIChatBoxComponent();
            box.screenSpace = true;
            GameObject boxObj = g.add("Radio Box", 10, 10, box);
            StoryManager sm = new StoryManager();
            sm.dialogBox = box;
            sm.stageLines = new String[] {"Find the radio.", "Radio found. Go east.", "Light the flare.", "Get to the helipad."};
            sm.showDebug = false;
            g.add("Story", 0, 0, sm);
            g.frames(2);
            check("Find the radio.".equals(box.fullText) && boxObj.isActive(),
                "The first objective is spoken in the chat box when play starts");
            sm.OnTrigger("radio");
            g.frames(1);
            check(sm.questStage == 1 && "Radio found. Go east.".equals(box.fullText),
                "Reaching a story spot advances the story and says the next line");
        } finally {
            g.end();
        }
    }

    private void testChatBoxTypesOutWhatItIsTold() {
        UIChatBoxComponent box = new UIChatBoxComponent();
        box.say("Hello there");
        boolean typing = box.currentText.length() < "Hello there".length();
        long until = System.currentTimeMillis() + 3000;
        try {
            while (!"Hello there".equals(box.currentText) && System.currentTimeMillis() < until) {
                javax.swing.SwingUtilities.invokeAndWait(() -> {});
                Thread.sleep(20);
            }
        } catch (Exception e) {
            check(false, "Waiting for the typewriter failed: " + e);
        }
        check(typing && "Hello there".equals(box.currentText),
            "A chat box told something new types it out, in the standalone game too");
    }

    private void testRepairingAnUpgradePlaysItsClip() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            p.GetComponent(InventorySystem.class).add("materials", 3);
            UpgradePoint up = new UpgradePoint();
            up.zoneId = "barricade";
            up.upgradeId = "barbed_1";
            up.costMaterials = 3;
            up.showDebug = false;
            TriggerZone tz = new TriggerZone();
            tz.zoneId = "barricade";
            tz.radius = 30;
            tz.showDebug = false;
            tz.notifyManagerObject = "Barricade";
            AnimationComponent anim = clips("broken", "repaired");
            anim.play("broken");
            g.add("Barricade", 300, 100, tz, up, new SpriteComponent(), anim);
            g.frames(2);
            p.setGameObject_XPos(300);
            g.frames(2);
            check(up.repaired && "repaired".equals(anim.currentClip),
                "Repairing a barricade spends the materials and shows its repaired clip");
            up.durabilityLeft = 1;
            up.onNightEnd(null);
            check(!up.repaired && "broken".equals(anim.currentClip), "When it breaks it shows the broken clip again");
        } finally {
            g.end();
        }
    }

    // ==========================================
    // DEBUG DRAWING
    // ==========================================

    private static boolean drawsAnything(ScriptObject script) {
        Scene s = new Scene();
        GameObject o = new GameObject(40, 40, "Probe");
        o.Add_Script(script);
        s.Add_GameObjects(o);
        BufferedImage img = new BufferedImage(120, 120, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        script.Render(g, o);
        g.dispose();
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++)
                if ((img.getRGB(x, y) >>> 24) != 0) return true;
        return false;
    }

    private void testDebugDrawingCanBeSwitchedOff() {
        HealthSystem hs = new HealthSystem();
        hs.currentHealth = 50;
        TriggerZone tz = new TriggerZone();
        LootDrop ld = new LootDrop();
        NightManager nm = new NightManager();
        StoryManager sm = new StoryManager();
        ExtractionManager em = new ExtractionManager();
        RespawnManager rm = new RespawnManager();
        UpgradePoint up = new UpgradePoint();
        EnemyAI ai = new EnemyAI();
        PlayerController pc = new PlayerController();
        SceneSwitcher sw = new SceneSwitcher();
        boolean allDrawByDefault = drawsAnything(hs) && drawsAnything(tz) && drawsAnything(ld) && drawsAnything(nm)
            && drawsAnything(sm) && drawsAnything(em) && drawsAnything(rm) && drawsAnything(up)
            && drawsAnything(ai) && drawsAnything(pc) && drawsAnything(sw);
        check(allDrawByDefault, "The scripts still draw their debug info by default");
        hs.showDebug = tz.showDebug = ld.showDebug = nm.showDebug = sm.showDebug = em.showDebug = false;
        rm.showDebug = up.showDebug = ai.showDebug = false;
        pc.showLabel = false;
        sw.showPortal = false;
        boolean noneDraw = !drawsAnything(tz) && !drawsAnything(ld) && !drawsAnything(nm)
            && !drawsAnything(sm) && !drawsAnything(em) && !drawsAnything(rm) && !drawsAnything(up)
            && !drawsAnything(ai) && !drawsAnything(pc) && !drawsAnything(sw);
        check(noneDraw, "Each can switch its debug drawing off for a finished game");
        hs.showBar = false;
        check(!drawsAnything(hs), "The health bar can be hidden too");
    }

    // ==========================================
    // RESPAWN, ZOMBIES, EXTRACTION, SCENES, NIGHT
    // ==========================================

    private void testRespawnWorksWithoutNetworking() {
        Game g = new Game();
        try {
            GameObject p = player(g, 500, 500);
            RespawnManager rm = new RespawnManager();
            rm.spawnX = 64;
            rm.spawnY = 80;
            rm.showDebug = false;
            g.add("Respawn", 0, 0, rm);
            g.frames(2);
            p.GetComponent(InventorySystem.class).add("food", 3);
            p.GetComponent(HealthSystem.class).TakeDamage(1000);
            g.frames(2);
            check(rm.spiritCount == 1 && p.GetComponent(InventorySystem.class).countOf("food") == 0,
                "A standalone player who dies becomes a spirit and loses their items");
            rm.onDawn();
            g.frames(1);
            check(p.GetComponent(HealthSystem.class).isAlive() && p.getGameObject_XPos() == 64 && p.getGameObject_YPos() == 80,
                "At dawn the player comes back at the respawn point with full health");
        } finally {
            g.end();
        }
    }

    private void testZombiesFaceTheWayTheyWalk() {
        Game g = new Game();
        try {
            player(g, 100, 300);
            EnemyAI ai = new EnemyAI();
            ai.detectionRange = 400;
            ai.showDebug = false;
            SpriteComponent sprite = new SpriteComponent();
            g.add("Zombie 1", 300, 300, collider(20, 20), ai, sprite, new HealthSystem());
            g.frames(10);
            check(sprite.flipX, "A zombie chasing to the left faces left");
        } finally {
            g.end();
        }
    }

    /** Writes a small scene file and returns its path. */
    private String sceneFile(String name, String objectName) {
        Scene s = new Scene();
        s.Add_GameObjects(new GameObject(0, 0, objectName));
        File f = new File(tmp, name + "_scene.json");
        s.saveScene(f.getPath());
        return f.getPath();
    }

    private void testExtractionLoadsTheEndingScene() {
        Game g = new Game();
        try {
            String ending = sceneFile("ending", "The End");
            GameObject p = player(g, 100, 100);
            ExtractionManager em = new ExtractionManager();
            em.extractionActive = true;
            em.boardSeconds = 0.2f;
            em.showDebug = false;
            SceneSwitcher sw = new SceneSwitcher();
            sw.targetScenePath = ending;
            sw.triggerOnCollision = false;
            sw.saveBeforeSwitch = false;
            sw.showPortal = false;
            g.add("Extraction", 0, 0, em, sw);
            g.frames(2);
            em.OnZoneTrigger("helipad", p);
            g.frames(30);
            check(g.scene.findGameObject("The End") != null,
                "Boarding at the helipad finishes extraction and the game loads the ending scene");
        } finally {
            g.end();
        }
    }

    private void testSceneSwitcherLoadsThroughTheGameLoop() {
        Game g = new Game();
        try {
            String next = sceneFile("next", "Next Level Thing");
            player(g, 100, 100);
            SceneSwitcher sw = new SceneSwitcher();
            sw.targetScenePath = next;
            sw.saveBeforeSwitch = false;
            sw.showPortal = false;
            g.add("Exit", 100, 100, collider(30, 30), sw);
            Scene before = g.scene;
            g.frames(3);
            check(g.scene != before && g.scene.findGameObject("Next Level Thing") != null
                    && EngineContext.getActiveScene() == g.scene,
                "Walking into a level exit switches the running game to the next scene");
        } finally {
            g.end();
        }
    }

    private void testSceneSwitcherButton() {
        Game g = new Game();
        try {
            String next = sceneFile("again", "Again Thing");
            UIButtonComponent b = new UIButtonComponent();
            b.screenSpace = true;
            b.width = 100;
            b.height = 30;
            SceneSwitcher sw = new SceneSwitcher();
            sw.targetScenePath = next;
            sw.triggerOnCollision = false;
            sw.saveBeforeSwitch = false;
            sw.showPortal = false;
            sw.button = b;
            g.add("Play Again", 50, 50, b, sw);
            g.frames(1);
            g.click(60, 60);
            g.frames(2);
            check(g.scene.findGameObject("Again Thing") != null, "A button can load a scene through a SceneSwitcher");
        } finally {
            g.end();
        }
    }

    private void testNightWaveSizeComesFromTheScene() {
        Game g = new Game();
        try {
            NightManager nm = new NightManager();
            nm.dayLength = 1;
            nm.warningLength = 1;
            nm.nightLength = 30;
            nm.baseWave = 3;
            nm.wavePerNight = 1;
            nm.dayBudget = 0;
            nm.showDebug = false;
            g.add("Night", 0, 0, nm);
            g.add("ZombieSpawn_1", 400, 400);
            for (int i = 0; i < 8; i++) g.add("ZombiePool_" + i, -9999, -9999, new HealthSystem());
            g.frames(150);
            int out = 0;
            for (GameObject z : named(g.scene, "ZombiePool_")) if (z.getGameObject_XPos() != -9999) out++;
            check(nm.phase == NightManager.PHASE_NIGHT && out == 4,
                "The night's wave size comes from the scene (3 + 1 per night = " + out + ")");
        } finally {
            g.end();
        }
    }

    // ==========================================
    // GUN FEEDBACK, RESTART, HUD
    // ==========================================

    /** Counts directional emits (the muzzle flash) and remembers the last angle. */
    private static final class CountingMuzzle extends ParticleEffectComponent {
        int shots;
        float angle = Float.NaN;
        @Override public void emitDirectional(GameObject parent, float a, float spread) { shots++; angle = a; }
    }

    private void testAShotPlaysTheGunSoundAndMuzzleFlash() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            CountingSfx sfx = new CountingSfx();
            CountingMuzzle muzzle = new CountingMuzzle();
            p.Add_Script(sfx);
            p.Add_Script(muzzle);
            g.frames(2);
            g.tap(KeyEvent.VK_SPACE);
            g.frames(1);
            check(sfx.plays == 1, "A shot plays the player's gun sound (" + sfx.plays + ")");
            check(muzzle.shots == 1 && Math.abs(muzzle.angle) < 0.01f,
                "A shot flashes particles out of the muzzle, the way the player faces (" + muzzle.angle + ")");
        } finally {
            g.end();
        }
    }

    private void testRRestartsTheLevel() {
        File f = new File(tmp, "restart_scene.json");
        Scene s = new Scene();
        s.Add_GameObjects(new GameObject(0, 0, "Fresh Box"));
        s.saveScene(f.getPath());
        Game g = new Game();
        try {
            MenuController m = menu(g, false);
            g.scene.setFilePath(f.getPath());
            g.frames(2);
            m.gameStarted = true;
            Scene before = g.scene;
            g.tap(KeyEvent.VK_R);
            g.frames(1);
            check(g.scene != before && g.scene.findGameObject("Fresh Box") != null,
                "R loads the level again from its file");
        } finally {
            g.end();
        }
    }

    private void testHudShowsWhatThePlayerCarries() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 100);
            p.GetComponent(InventorySystem.class).add("food", 2);
            p.GetComponent(InventorySystem.class).add("materials", 3);
            SurvivalHUDScript hud = new SurvivalHUDScript();
            g.add("HUD", 0, 0, hud);
            g.frames(1);
            List<String> lines = hud.lineTexts(g.scene);
            boolean health = false, bag = false;
            for (String l : lines) {
                if (l.contains("Health 100/100")) health = true;
                if (l.contains("food 2") && l.contains("materials 3")) bag = true;
            }
            check(health, "The HUD shows the player's health " + lines);
            check(bag, "The HUD shows what the player carries");
        } finally {
            g.end();
        }
    }

    private void testADeadZombieStopsChasing() {
        Game g = new Game();
        try {
            GameObject p = player(g, 100, 300);
            EnemyAI ai = new EnemyAI();
            ai.detectionRange = 400;
            ai.showDebug = false;
            ai.contactDamage = 10;
            HealthSystem zh = new HealthSystem();
            zh.showBar = false;
            GameObject z = g.add("ZombiePool_1", 140, 300, collider(20, 20), ai, zh);
            g.frames(3);
            zh.TakeDamage(1000);
            int x = z.getGameObject_XPos();
            HealthSystem ph = p.GetComponent(HealthSystem.class);
            int hp = ph.currentHealth;
            g.frames(60);
            check(z.getGameObject_XPos() == x && ph.currentHealth == hp,
                "A zombie shot dead stops chasing and can't hurt anyone (" + x + " -> " + z.getGameObject_XPos() + ")");
        } finally {
            g.end();
        }
    }

    private void testDeadZombiesAreClearedByDayToo() {
        Game g = new Game();
        try {
            NightManager nm = new NightManager();
            nm.dayLength = 100;
            nm.dayBudget = 0;
            nm.showDebug = false;
            g.add("Night", 0, 0, nm);
            HealthSystem zh = new HealthSystem();
            GameObject z = g.add("ZombiePool_1", 400, 400, zh);
            g.frames(2);
            zh.TakeDamage(1000);
            g.frames(2);
            check(nm.phase == NightManager.PHASE_DAY && z.getGameObject_XPos() == nm.hiddenX,
                "A zombie killed in daylight is cleared off the map, back into the pool");
        } finally {
            g.end();
        }
    }

    private void testTheCameraStaysInsideTheLevel() {
        Game g = new Game();
        try {
            CameraFollowComponent follow = new CameraFollowComponent();
            follow.boundsWidth = 1000;
            follow.boundsHeight = 800;
            GameObject p = g.add("Player", 10, 10, follow);
            g.frames(3);
            boolean topLeft = g.camera.getX() >= 0f && g.camera.getY() >= 0f;
            p.setGameObject_XPos(995);
            p.setGameObject_YPos(795);
            g.frames(60);
            check(topLeft && g.camera.getX() <= 1000 - 320 && g.camera.getY() <= 800 - 180,
                "The follow camera can be kept inside the level (" + g.camera.getX() + ", " + g.camera.getY() + ")");
        } finally {
            g.end();
        }
    }

    private void testGettingHurtCanShakeTheScreen() {
        engine.ScreenShake.stop();
        HealthSystem quiet = new HealthSystem();
        quiet.currentHealth = 100;
        quiet.TakeDamage(10);
        boolean stillByDefault = !engine.ScreenShake.isShaking();
        HealthSystem hs = new HealthSystem();
        hs.currentHealth = 100;
        hs.shakeOnHit = 5f;
        hs.TakeDamage(10);
        check(stillByDefault && engine.ScreenShake.isShaking(), "Getting hurt can shake the screen");
        engine.ScreenShake.stop();
    }

    private static MenuController menuIn(Scene scene) {
        for (GameObject o : scene.getAllGameObjectsFlat()) {
            MenuController m = o.GetComponent(MenuController.class);
            if (m != null) return m;
        }
        return null;
    }

    private void testRestartSkipsTheMainMenu() {
        File f = new File(tmp, "menu_restart_scene.json");
        Game g = new Game();
        try {
            menu(g, true);
            g.scene.saveScene(f.getPath());
            g.scene = Scene.loadScene(f.getPath());
            g.scene.setFilePath(f.getPath());
            EngineContext.initialize(g.cs, g.scene);
            engine.ScriptHooks.notifyPlayStarted(g.scene);
            g.frames(2);
            g.click(120, 70);   // Start
            g.frames(1);
            g.tap(KeyEvent.VK_R);
            g.frames(2);
            MenuController fresh = menuIn(g.scene);
            check(fresh != null && !fresh.isMenuOpen() && fresh.gameStarted
                    && !EngineContext.isGamePaused(),
                "After R the level starts straight away, without the main menu");
            g.key(KeyEvent.VK_ESCAPE, true);
            g.key(KeyEvent.VK_ESCAPE, false);
            g.frames(1);
            check(fresh != null && fresh.isMenuOpen(), "Esc still opens the pause menu after a restart");
        } finally {
            g.end();
        }
    }

    private void testAReferenceToAComponentOnTheSameObjectIsKept() {
        Scene s = new Scene();
        UIButtonComponent b = new UIButtonComponent();
        b.text = "Again";
        SceneSwitcher sw = new SceneSwitcher();
        sw.button = b;
        GameObject o = new GameObject(10, 10, "Play Again");
        o.Add_Script(b);
        o.Add_Script(sw);
        s.Add_GameObjects(o);
        File f = new File(tmp, "same_object_ref_scene.json");
        s.saveScene(f.getPath());
        Scene loaded = Scene.loadScene(f.getPath());
        GameObject lo = loaded == null ? null : loaded.findGameObject("Play Again");
        SceneSwitcher lsw = lo == null ? null : lo.GetComponent(SceneSwitcher.class);
        check(lsw != null && lsw.button == lo.GetComponent(UIButtonComponent.class),
            "A script's reference to a component on its own object survives save and load");
    }

    private void testAPointBlankShotHits() {
        Game g = new Game();
        try {
            player(g, 100, 100);
            HealthSystem zh = new HealthSystem();
            zh.maxHealth = 100;
            zh.invincibilityDuration = 0f;
            g.add("Zombie 1", 112, 100, collider(20, 20), zh);   // the muzzle is inside it
            g.frames(2);
            g.tap(KeyEvent.VK_SPACE);
            g.frames(3);
            check(zh.currentHealth == 75, "A shot at a zombie touching the player hits it (" + zh.currentHealth + ")");
        } finally {
            g.end();
        }
    }

    /**
     * The editor compiles userScripts into bin/ when Play is pressed, and scene
     * loading prefers bin/ for hot reload. A standalone game must not pick up
     * an old copy from there.
     */
    private void testTheStandaloneGameUsesItsOwnScripts() {
        String src = "";
        try {
            src = new String(java.nio.file.Files.readAllBytes(new File("src/main/StandalonePlayer.java").toPath()));
        } catch (java.io.IOException e) {
            check(false, "StandalonePlayer.java can be read: " + e);
            return;
        }
        check(src.contains("ScriptObjectAdapter.setScriptClassDir(\"\")"),
            "The standalone game plays the scripts it was built with, not an old copy in the editor's bin/");
    }

    private void testANewSceneStartsInDaylight() {
        Game g = new Game();
        try {
            String next = sceneFile("daylight", "Morning Thing");
            g.frames(1);
            engine.LightSystem.setAmbientLevel(0.1f);   // night in the level being left
            SceneLoader.requestLoad(next);
            g.frames(1);
            check(g.scene.findGameObject("Morning Thing") != null && engine.LightSystem.getAmbientLevel() == 1f,
                "A newly loaded scene starts in daylight, not in the last scene's night");
            engine.LightSystem.setAmbientLevel(0.1f);
            GameLoopRunner.stop(null, null);
            check(engine.LightSystem.getAmbientLevel() == 1f, "Stopping play brings back daylight");
        } finally {
            engine.LightSystem.setAmbientLevel(1f);
            g.end();
        }
    }
}
