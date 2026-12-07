package testScripts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import components.CommandProcessor;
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
import engine.ScriptHooks;
import engine.ScriptObject;
import engine.save.GameSave;
import components.RoomDescriber;
import engine.story.StoryLog;
import engine.story.WorldListener;

/**
 * The World is the hub of a text adventure: rooms are scenes it loads, it
 * keeps where every item is, which rooms were visited and the game's
 * variables, and it gives the command processor go, look, take, drop and
 * inventory.
 * <p>
 * Map used here: cave --north--> hall, hall --south--> cave, cave --east-->
 * garden, and garden has no way back (a one-way corridor). The eye starts in
 * the hall, the toe in the garden.
 * </p>
 */
public class TestWorld {

    private static final float DT = 1f / 60f;

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private File dir;

    public void run() {
        results.add("=== TestWorld ===");
        dir = new File(System.getProperty("java.io.tmpdir"), "world_" + System.nanoTime());
        dir.mkdirs();
        Scene previousScene = EngineContext.getActiveScene();
        InputManager previousInput = InputManager.getCurrent();
        try {
            writeRooms();
            testPlayStartsInTheRoomOfTheScene();
            testAHubSceneGoesToTheStartRoom();
            testGoingThroughAnExitLoadsTheRoomScene();
            testOneWayCorridor();
            testFirstVisitAndLaterDescriptions();
            testItemsLyingInARoomAreListed();
            testTakeAndDropMoveItemsBetweenRoomsAndInventory();
            testDroppedItemsStayWhenYouComeBack();
            testDescribersChangeTheText();
            testVariables();
            testListenersHearRoomsAndItems();
            testTheWorldSavesAndLoadsItsState();
            testBuiltInCommandsAndTheirReplies();
            testSuggestionsFollowTheRoom();
            testListenerTextFollowsTheCommandsReply();
            testItemsShowTheirInitialTextUntilMoved();
        } finally {
            SceneLoader.reset();
            GameSave.flush();
            GameSave.setDirectory("saves");
            GameSave.useSlot("save");
            EngineContext.initialize(new CollisionSystem(), previousScene);
            InputManager.setCurrent(previousInput);
            deleteTree(dir);
        }
        results.add("TestWorld: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private String path(String room) {
        return new File(dir, room + "_scene.json").getPath();
    }

    private static GameObject roomObject(String name, String north, String south, String east, String west,
                                         String description, String first, String later) {
        GameObject o = new GameObject(0, 0, "Room");
        RoomComponent r = new RoomComponent();
        r.roomName = name;
        r.north = north;
        r.south = south;
        r.east = east;
        r.west = west;
        r.description = description;
        r.firstVisitText = first;
        r.laterVisitText = later;
        o.Add_Script(r);
        return o;
    }

    private void writeRooms() {
        save("cave", roomObject("cave", "hall", "", "garden", "",
            "You are in a dark cave.", "Three witches greet you.", "The witches glare."));
        save("hall", roomObject("hall", "", "cave", "", "", "A long hall.", "", ""));
        save("garden", roomObject("garden", "", "", "", "", "A walled garden.", "", ""));
    }

    private void save(String name, GameObject room) {
        Scene s = new Scene();
        s.Add_GameObjects(room);
        s.saveScene(path(name));
    }

    /** A playing game: a kept hub with the World, the commands and the log, in a loaded room scene. */
    private final class Game {
        final Camera camera = new Camera(320, 240);
        final CollisionSystem cs = new CollisionSystem();
        final GameObject hub = new GameObject(0, 0, "Hub");
        final WorldComponent world = new WorldComponent();
        final CommandProcessor commands = new CommandProcessor();
        final UIStoryLogComponent log = new UIStoryLogComponent();
        Scene scene;

        /** Starts playing the given room's scene (or an empty hub scene for null). */
        Game(String startScene) {
            SceneLoader.reset();
            log.typeOut = false;
            hub.setKeepOnLoad(true);
            hub.Add_Script(world);
            hub.Add_Script(commands);
            hub.Add_Script(log);
            world.addRoom("cave", path("cave"));
            world.addRoom("hall", path("hall"));
            world.addRoom("garden", path("garden"));
            world.startRoom = "cave";
            world.addItem("eye", "an eye of newt", "A poster of Newt stares at you.", "hall", "eye of newt", "newt");
            world.addItem("toe", "a toe of frog", "A box of crunchy frogs sits here.", "garden", "frog");
            scene = startScene != null ? Scene.loadScene(path(startScene)) : new Scene();
            scene.GetGameObjects().add(hub);
            scene.invalidateFlatListCache();
            EngineContext.initialize(cs, scene);
            ScriptHooks.notifyPlayStarted(scene);
            tick();
        }

        void tick() { scene = GameLoopRunner.tick(DT, camera, cs, scene, null); }

        /** Runs a command and the frame after it, where a room change happens. */
        void type(String line) {
            commands.submit(line);
            tick();
        }

        String room() {
            for (GameObject o : scene.getAllGameObjectsFlat()) {
                RoomComponent r = o.GetComponent(RoomComponent.class);
                if (r != null) return r.roomName;
            }
            return null;
        }

        String lastSaid() {
            List<StoryLog.Entry> e = log.log().entries();
            for (int i = e.size() - 1; i >= 0; i--) {
                if (e.get(i).speaker() == StoryLog.Speaker.NARRATOR) return e.get(i).text();
            }
            return "";
        }
    }

    /** Changes the text of the hall: the poster is defaced once the eye is gone. */
    public static final class PosterDescriber implements ScriptObject, RoomDescriber {
        @Override public void Update(GameObject parent) {}
        @Override public String describe(WorldComponent world, String text) {
            if (!"hall".equals(world.currentRoom())) return text;
            return world.getBool("poster_defaced") ? text + " The poster is defaced." : text;
        }
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testPlayStartsInTheRoomOfTheScene() {
        Game g = new Game("hall");
        check("hall".equals(g.world.currentRoom()), "Playing a room scene starts in that room");
        check(g.lastSaid().startsWith("A long hall."), "And describes it: " + g.lastSaid());
    }

    private void testAHubSceneGoesToTheStartRoom() {
        Game g = new Game(null);
        check("cave".equals(g.room()) && "cave".equals(g.world.currentRoom()),
            "A scene without a room loads the World's start room");
        check(g.scene.getAllGameObjectsFlat().contains(g.hub), "The hub comes along");
    }

    private void testGoingThroughAnExitLoadsTheRoomScene() {
        Game g = new Game("cave");
        Scene before = g.scene;
        g.type("go north");
        check(g.scene != before && "hall".equals(g.room()), "\"go north\" loads the hall's scene");
        check("hall".equals(g.world.currentRoom()), "The World is in the hall");
        check(g.lastSaid().startsWith("A long hall."), "The new room is described");
        g.type("s");
        check("cave".equals(g.room()), "\"s\" goes back south");
    }

    private void testOneWayCorridor() {
        Game g = new Game("cave");
        g.type("east");
        check("garden".equals(g.room()), "The corridor east leads to the garden");
        Scene before = g.scene;
        g.type("west");
        check("You can't go that way.".equals(g.lastSaid()), "There is no way back: " + g.lastSaid());
        check(g.scene == before, "And no scene is loaded");
    }

    private void testFirstVisitAndLaterDescriptions() {
        Game g = new Game("cave");
        check(g.lastSaid().equals("You are in a dark cave.\n\nThree witches greet you."),
            "The first visit adds the first-visit text: " + g.lastSaid());
        g.type("north");
        g.type("south");
        check(g.lastSaid().equals("You are in a dark cave.\n\nThe witches glare."),
            "Later visits add the later text: " + g.lastSaid());
        g.type("look");
        check(g.lastSaid().equals("You are in a dark cave.\n\nThe witches glare."), "LOOK shows the room again");
    }

    private void testItemsLyingInARoomAreListed() {
        Game g = new Game("cave");
        g.type("north");
        check(g.lastSaid().endsWith("\n\nA poster of Newt stares at you."), "Items lying here are listed: " + g.lastSaid());
        check(g.world.itemsIn("hall").equals(List.of("eye")), "itemsIn lists them");
    }

    private void testTakeAndDropMoveItemsBetweenRoomsAndInventory() {
        Game g = new Game("hall");
        g.type("take newt");
        check("Taken.".equals(g.lastSaid()) && g.world.inventory().equals(List.of("eye")),
            "Taking an item puts it in the inventory");
        check(g.world.itemsIn("hall").isEmpty(), "It is no longer in the room");
        g.type("south");
        g.type("drop eye");
        check("Dropped.".equals(g.lastSaid()) && g.world.itemsIn("cave").equals(List.of("eye")),
            "Dropping it leaves it in the room you are in");
        check(g.world.inventory().isEmpty(), "And takes it out of the inventory");
    }

    private void testDroppedItemsStayWhenYouComeBack() {
        Game g = new Game("hall");
        g.type("take eye");
        g.type("south");
        g.type("drop eye");
        g.type("north");
        g.type("south");
        check(g.lastSaid().contains("A poster of Newt stares at you."),
            "An item dropped in a room is still there after the room's scene is loaded again");
    }

    private void testDescribersChangeTheText() {
        Game g = new Game("hall");
        g.hub.Add_Script(new PosterDescriber());
        g.world.set("poster_defaced", true);
        g.type("look");
        check(g.lastSaid().startsWith("A long hall. The poster is defaced."),
            "Scripts that implement RoomDescriber change the description: " + g.lastSaid());
    }

    private void testVariables() {
        Game g = new Game("cave");
        g.world.set("score", 3);
        g.world.set("name", "Macbeth");
        g.world.set("brave", true);
        check(g.world.getInt("score") == 3 && "Macbeth".equals(g.world.getString("name")) && g.world.getBool("brave"),
            "Variables keep numbers, text and flags");
        check(g.world.getInt("missing") == 0 && g.world.getString("missing") == null && !g.world.getBool("missing"),
            "Missing variables read as 0, null and false");
    }

    private void testListenersHearRoomsAndItems() {
        Game g = new Game("cave");
        List<String> heard = new ArrayList<>();
        g.world.addWorldListener(new WorldListener() {
            @Override public void roomEntered(String room, boolean firstVisit) { heard.add("enter " + room + " " + firstVisit); }
            @Override public void itemTaken(String item) { heard.add("take " + item); }
            @Override public void itemDropped(String item, String room) { heard.add("drop " + item + " " + room); }
        });
        g.type("north");
        g.type("take eye");
        g.type("south");
        g.type("drop eye");
        check(heard.equals(List.of("enter hall true", "take eye", "enter cave false", "drop eye cave")),
            "Listeners hear rooms entered and items taken and dropped: " + heard);
        check(g.world.isVisited("cave") && g.world.isVisited("hall") && !g.world.isVisited("garden"),
            "Visited rooms are remembered");
    }

    private void testTheWorldSavesAndLoadsItsState() {
        GameSave.setDirectory(new File(dir, "saves").getPath());
        GameSave.useSlot("world");
        Game g = new Game("cave");
        g.type("north");
        g.type("take eye");
        g.world.set("poster_defaced", true);
        GameSave.save(g.hub);
        GameSave.flush();
        GameSave.forgetMemory();

        Game fresh = new Game("cave");   // the game opened again
        check(GameSave.hasSave(fresh.hub), "The hub has a save");
        GameSave.load(fresh.hub);
        fresh.tick();
        check("hall".equals(fresh.room()) && "hall".equals(fresh.world.currentRoom()),
            "Loading the World goes back to the saved room's scene");
        check(fresh.world.inventory().equals(List.of("eye")), "The inventory comes back");
        check(fresh.world.isVisited("hall") && fresh.world.getBool("poster_defaced"), "Visits and variables come back");
    }

    private void testBuiltInCommandsAndTheirReplies() {
        Game g = new Game("cave");
        g.type("take frog");
        check("You don't see that here.".equals(g.lastSaid()), "Taking what isn't here: " + g.lastSaid());
        g.type("drop eye");
        check("You aren't carrying that.".equals(g.lastSaid()), "Dropping what you don't carry: " + g.lastSaid());
        g.type("inventory");
        check("You are carrying nothing.".equals(g.lastSaid()), "An empty inventory: " + g.lastSaid());
        g.type("go");
        check("Go where?".equals(g.lastSaid()), "Go without a direction: " + g.lastSaid());
        g.type("move north");
        g.type("get eye");
        g.type("i");
        check("You are carrying:\n  an eye of newt".equals(g.lastSaid()), "The inventory lists items: " + g.lastSaid());
    }

    private void testSuggestionsFollowTheRoom() {
        Game g = new Game("cave");
        List<String> s = new ArrayList<>();
        for (engine.story.Suggestion x : g.commands.suggest("go ")) s.add(x.label());
        check(s.equals(List.of("east", "north")), "Go suggests only the exits of this room: " + s);
        s.clear();
        g.type("north");
        for (engine.story.Suggestion x : g.commands.suggest("take ")) s.add(x.label());
        check(s.equals(List.of("eye")), "Take suggests only what lies here: " + s);
    }

    private void testItemsShowTheirInitialTextUntilMoved() {
        Game g = new Game("cave");
        g.world.item("eye").initialText = "A poster of Newt hangs here, its large eyes watching you.";
        g.type("north");
        check(g.lastSaid().endsWith("A poster of Newt hangs here, its large eyes watching you.")
            && !g.lastSaid().contains("stares at you"), "Until it is moved, an item shows its initial text: " + g.lastSaid());
        check(!g.world.isMoved("eye"), "It hasn't moved");
        g.type("take eye");
        g.type("drop eye");
        g.type("look");
        check(g.world.isMoved("eye") && g.lastSaid().endsWith("A poster of Newt stares at you."),
            "Once moved, it shows its room text: " + g.lastSaid());
    }

    private void testListenerTextFollowsTheCommandsReply() {
        Game g = new Game("hall");
        g.world.addWorldListener(new WorldListener() {
            @Override public void itemTaken(String item) { g.world.say("The poster tears."); }
        });
        g.type("take eye");
        List<StoryLog.Entry> e = g.log.log().entries();
        check("Taken.".equals(e.get(e.size() - 2).text()) && "The poster tears.".equals(e.get(e.size() - 1).text()),
            "\"Taken.\" comes first and what listeners say follows it");
    }
}
