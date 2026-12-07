package testScripts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import components.CommandProcessor;
import components.ParticleEffectComponent;
import components.RoomComponent;
import components.UIStoryLogComponent;
import components.WorldComponent;
import engine.Camera;
import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.Scene;
import engine.SceneLoader;
import engine.ScreenShake;
import engine.ScriptHooks;
import engine.ScriptObjectAdapter;
import engine.save.GameSave;
import engine.story.StoryLog;

/**
 * The Macbeth adventure sample (samples/macbeth), played through the way a
 * player would: typed commands, room by room, to the witches' brew.
 */
public class TestMacbethSample {

    private static final float DT = 1f / 60f;
    private static final String SCENES = "samples/macbeth/scenes/";

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private File saves;

    public void run() {
        results.add("=== TestMacbethSample ===");
        String previousDir = ScriptObjectAdapter.getScriptClassDir();
        Scene previousScene = EngineContext.getActiveScene();
        InputManager previousInput = InputManager.getCurrent();
        saves = new File(System.getProperty("java.io.tmpdir"), "macbeth_" + System.nanoTime());
        GameSave.setDirectory(saves.getPath());
        GameSave.useSlot("save");
        ScriptObjectAdapter.setScriptClassDir("");   // the scripts this test was built with
        try {
            if (!new File(SCENES + "room1_scene.json").isFile()) {
                check(false, "The sample's scenes are in " + SCENES);
                return;
            }
            testEveryRoomHasItsExits();
            testANewGameAsksForTheName();
            testTheWinningRun();
            testTheNameIsRememberedNextTime();
            testSaveAndRestore();
            testQuit();
        } finally {
            SceneLoader.reset();
            ScreenShake.stop();
            GameSave.flush();
            GameSave.setDirectory("saves");
            ScriptObjectAdapter.setScriptClassDir(previousDir);
            EngineContext.initialize(new CollisionSystem(), previousScene);
            InputManager.setCurrent(previousInput);
            deleteTree(saves);
            results.add("TestMacbethSample: " + passed + " passed, " + failed + " failed");
        }
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    // ==========================================
    // PLAYING
    // ==========================================

    /** The sample, playing from room 1 as the player starts it. */
    private static final class Play {
        final Camera camera = new Camera(768, 432);
        final CollisionSystem cs = new CollisionSystem();
        Scene scene;

        Play() {
            SceneLoader.reset();
            scene = Scene.loadScene(SCENES + "room1_scene.json");
            EngineContext.initialize(cs, scene);
            ScriptHooks.notifyPlayStarted(scene);
            tick();
        }

        void tick() { scene = GameLoopRunner.tick(DT, camera, cs, scene, null); }

        <T extends engine.ScriptObject> T find(Class<T> type) {
            for (GameObject o : scene.getAllGameObjectsFlat()) {
                T t = o.GetComponent(type);
                if (t != null) return t;
            }
            return null;
        }

        GameObject object(String name) { return scene.findGameObject(name); }

        void type(String line) {
            find(CommandProcessor.class).submit(line);
            tick();
        }

        String room() {
            RoomComponent r = find(RoomComponent.class);
            return r != null ? r.roomName : null;
        }

        String lastSaid() {
            List<StoryLog.Entry> e = find(UIStoryLogComponent.class).log().entries();
            for (int i = e.size() - 1; i >= 0; i--) {
                if (e.get(i).speaker() == StoryLog.Speaker.NARRATOR) return e.get(i).text();
            }
            return "";
        }

        String allSaid() {
            StringBuilder sb = new StringBuilder();
            for (StoryLog.Entry e : find(UIStoryLogComponent.class).log().entries()) sb.append(e.text()).append('\n');
            return sb.toString();
        }

        /** Answers the name questions with {@code name}. */
        void giveName(String name) {
            type(name);
            type("yes");
        }
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testEveryRoomHasItsExits() {
        String[][] map = {
            // room, north, south, east, west (from the PDF's map)
            { "1", "3", "8", "6", "5" },
            { "2", "", "2", "3", "2" },
            { "3", "", "1", "4", "2" },
            { "4", "", "6", "6", "" },
            { "5", "", "", "1", "7" },
            { "6", "4", "8", "9", "1" },
            { "7", "2", "", "", "5" },
            { "8", "", "", "6", "" },
            { "9", "6", "", "", "10" },
            { "10", "", "", "9", "" },
        };
        boolean all = true;
        StringBuilder wrong = new StringBuilder();
        for (String[] m : map) {
            Scene s = Scene.loadScene(SCENES + "room" + m[0] + "_scene.json");
            RoomComponent r = null;
            for (GameObject o : s.getAllGameObjectsFlat()) if (o.GetComponent(RoomComponent.class) != null) r = o.GetComponent(RoomComponent.class);
            boolean ok = r != null && m[0].equals(r.roomName)
                && m[1].equals(r.north) && m[2].equals(r.south) && m[3].equals(r.east) && m[4].equals(r.west);
            if (!ok) wrong.append(" room ").append(m[0]);
            all &= ok;
        }
        check(all, "Every room scene has the PDF map's exits, one-way corridors included" + wrong);
    }

    private void testANewGameAsksForTheName() {
        deleteTree(saves);
        GameSave.forgetMemory();
        Play p = new Play();
        check("1".equals(p.room()), "The adventure starts in room 1");
        check(p.allSaid().contains("You are in a dark cave. In the middle, there is a cauldron boiling."),
            "Room 1 is described");
        check(p.allSaid().contains("\"Mortal, we have summoned thee, make haste!"), "The witches speak on the first visit");
        check(p.lastSaid().startsWith("What is thy name, mortal?"), "A new game asks for the player's name: " + p.lastSaid());
        p.type("x");
        check(p.lastSaid().contains("What is thy name"), "A name that isn't a name is asked again: " + p.lastSaid());
        p.type("Macbeth");
        check(p.lastSaid().contains("Macbeth") && p.lastSaid().contains("yes or no"), "The name is confirmed: " + p.lastSaid());
        p.type("no");
        check(p.lastSaid().contains("What is thy name"), "Saying no asks again");
        p.giveName("Banquo");
        check(p.lastSaid().contains("Banquo"), "The player is greeted by name: " + p.lastSaid());
        GameObject player = p.object("Player");
        GameSave.flush();
        GameSave.forgetMemory();
        check(player != null && GameSave.hasSave(player), "The name is saved with GameSave.save(\"name\", player)");
    }

    private void testTheWinningRun() {
        deleteTree(saves);
        GameSave.forgetMemory();
        Play p = new Play();
        p.giveName("Banquo");
        p.type("score");
        check("Your score is 1 of 15.".equals(p.lastSaid()), "SCORE counts the rooms visited: " + p.lastSaid());

        ParticleEffectComponent thunder = p.object("Thunder").GetComponent(ParticleEffectComponent.class);
        check(thunder != null, "Room 1 has a particle effect for the thunderclap");

        String[] route = {
            "north", "3", "west", "2", "take eye", "2", "east", "3", "go east", "4", "take leg", "4",
            "move south", "6", "west", "1", "drop eye", "1", "drop leg", "1", "w", "5", "west", "7",
            "take frog", "7", "north", "2", "e", "3", "s", "1", "drop toe", "1", "south", "8",
            "take wing", "8", "east", "6", "east", "9", "west", "10", "take hair", "10", "east", "9",
            "north", "6", "west", "1", "drop wing", "1",
        };
        boolean onRoute = true;
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < route.length; i += 2) {
            p.type(route[i]);
            boolean ok = route[i + 1].equals(p.room());
            if (!ok) log.append(" [").append(route[i]).append(" -> ").append(p.room()).append(": ").append(p.lastSaid()).append("]");
            onRoute &= ok;
        }
        check(onRoute, "The route through all ten rooms follows the map" + log);
        check(!p.find(WorldComponent.class).getBool("won"), "Four ingredients are not enough");
        p.type("drop hair");
        check(p.lastSaid().contains("your adventure is at an end"), "Dropping the fifth ingredient wins: " + p.lastSaid());
        check(p.lastSaid().contains("Take lizard's leg and owlet's wing,"), "The witches chant the spell");
        check(p.find(WorldComponent.class).getBool("won"), "The game knows it is won");
        check(p.object("Cauldron").GetComponent(ParticleEffectComponent.class).particlesPerSecond > 20f,
            "The cauldron boils over with particles at the win");
        p.type("score");
        check("Your score is 15 of 15.".equals(p.lastSaid()), "All 15 points: " + p.lastSaid());
    }

    private void testTheNameIsRememberedNextTime() {
        Play p = new Play();   // the save from the winning run is still there
        check(p.lastSaid().contains("Welcome back, Banquo"), "Next time, load(player) brings the name back: " + p.lastSaid());
        p.type("look");
        check(p.lastSaid().startsWith("You are in a dark cave."), "And the game takes commands at once");
    }

    private void testSaveAndRestore() {
        Play p = new Play();
        p.type("north");
        p.type("west");
        p.type("take eye");
        p.type("look");
        check(p.lastSaid().contains("defaced poster of Newt Gingrich"), "Taking the eye defaces the poster: " + p.lastSaid());
        p.type("save");
        check(p.lastSaid().contains("saved"), "SAVE saves the game: " + p.lastSaid());
        p.type("east");
        p.type("drop eye");
        p.type("restore");
        p.tick();
        check("2".equals(p.room()), "RESTORE goes back to the saved room: " + p.room());
        check(p.find(WorldComponent.class).inventory().contains("eye"), "With the saved inventory");
        check(p.allSaid().contains("take eye") && !p.allSaid().contains("drop eye"),
            "And the saved story log, with what the player typed");
    }

    private void testQuit() {
        Play p = new Play();
        p.type("quit");
        check(p.lastSaid().contains("yes or no"), "QUIT asks first: " + p.lastSaid());
        p.type("yes");
        check(p.lastSaid().contains("adventure is at an end"), "And ends the adventure: " + p.lastSaid());
        check(!p.object("Input").GetComponent(components.UITextInputComponent.class).focused,
            "The input box stops taking commands");
    }
}
