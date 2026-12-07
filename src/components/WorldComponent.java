package components;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import engine.EngineContext;
import engine.EngineLog;
import engine.GameObject;
import engine.PlayStartListener;
import engine.Scene;
import engine.SceneLoadListener;
import engine.SceneLoader;
import engine.ScriptObject;
import engine.save.LoadListener;
import engine.story.WorldListener;

/**
 * The hub of a text adventure. Rooms are scenes: the World lists them, loads
 * the next one when the player walks through an exit, and describes it. It
 * keeps everything that must outlive a room's scene: where each item is,
 * which rooms were visited, and the game's variables.
 * <p>
 * Put it on a keep-on-load object together with a {@link CommandProcessor}
 * and a {@link UIStoryLogComponent}. When play starts it gives the processor
 * the usual commands: go/move/walk with north, south, east and west (and
 * n, s, e, w as shortcuts), look, take/get, drop and inventory.
 * </p>
 * <p>
 * Its state is in plain fields, so {@code GameSave.save(hubObject)} and
 * {@code GameSave.load(hubObject)} save and restore the game; after a load
 * the World walks back into the saved room.
 * </p>
 */
public class WorldComponent implements ScriptObject, PlayStartListener, SceneLoadListener, LoadListener {

    /** A room: its name and the scene file that holds it. */
    public static class Room {
        public String name = "";
        public String scene = "";
    }

    /** An item the player can carry. */
    public static class Item {
        /** Its canonical word, like "eye". */
        public String name = "";
        /** How the inventory lists it, like "an eye of newt". */
        public String title = "";
        /** Shown in a room's description while it lies there. */
        public String roomText = "";
        /** Shown instead of {@link #roomText} until the item is first picked up (empty: use roomText). */
        public String initialText = "";
        /** Where it lies when the game starts. */
        public String startRoom = "";
        /** Other words the player can use for it, like "eye of newt". */
        public ArrayList<String> words = new ArrayList<>();
    }

    /** Where the inventory is, in {@link #itemPlaces}. */
    public static final String CARRIED = "@player";

    // ==========================================
    // DEFINITION (scene JSON, or set from a setup script)
    // ==========================================
    public ArrayList<Room> rooms = new ArrayList<>();
    public String startRoom = "";
    public ArrayList<Item> items = new ArrayList<>();

    // ==========================================
    // STATE (saved with GameSave)
    // ==========================================
    public String currentRoom = "";
    /** Item name to the room it lies in, or {@link #CARRIED}. */
    public HashMap<String, String> itemPlaces = new HashMap<>();
    public ArrayList<String> visited = new ArrayList<>();
    public HashMap<String, String> variables = new HashMap<>();
    /** Items that have been picked up at least once. */
    public ArrayList<String> movedItems = new ArrayList<>();

    private transient List<WorldListener> listeners;
    private transient boolean placed;

    private List<WorldListener> listeners() {
        if (listeners == null) listeners = new CopyOnWriteArrayList<>();
        return listeners;
    }

    // ==========================================
    // DEFINITION API
    // ==========================================

    /** Adds a room and the scene file it lives in. */
    public void addRoom(String name, String scenePath) {
        Room r = new Room();
        r.name = name;
        r.scene = scenePath;
        rooms.removeIf(x -> x.name.equals(name));
        rooms.add(r);
    }

    /**
     * Adds an item.
     *
     * @param name      its canonical word
     * @param title     how the inventory lists it
     * @param roomText  shown while it lies in a room
     * @param startRoom where it lies at the start
     * @param words     other words for it
     */
    public void addItem(String name, String title, String roomText, String startRoom, String... words) {
        Item it = new Item();
        it.name = name;
        it.title = title;
        it.roomText = roomText;
        it.startRoom = startRoom;
        it.words = new ArrayList<>(List.of(words));
        items.removeIf(x -> x.name.equals(name));
        items.add(it);
        if (placed && !itemPlaces.containsKey(name)) itemPlaces.put(name, startRoom);
    }

    public void addWorldListener(WorldListener l) {
        if (l != null) listeners().add(l);
    }

    public void removeWorldListener(WorldListener l) {
        listeners().remove(l);
    }

    // ==========================================
    // MOVING
    // ==========================================

    /** @return the room the player is in */
    public String currentRoom() { return currentRoom; }

    /**
     * Walks to a room: its scene is loaded after this frame and the room is
     * described when it arrives.
     *
     * @return {@code false} if no such room is listed
     */
    public boolean goTo(String room) {
        Room r = room(room);
        if (r == null || r.scene == null || r.scene.isBlank()) {
            EngineLog.info("[World] No scene for room \"" + room + "\"");
            return false;
        }
        SceneLoader.requestLoad(r.scene);
        return true;
    }

    /**
     * Walks through an exit of the current room.
     *
     * @return {@code false} if the room has no exit that way
     */
    public boolean move(String direction) {
        RoomComponent here = currentRoomComponent();
        String to = here != null ? here.exit(direction) : null;
        return to != null && goTo(to);
    }

    /** @return the playing scene's room, or {@code null} */
    public RoomComponent currentRoomComponent() {
        return roomIn(EngineContext.getActiveScene());
    }

    /** @return {@code true} once the player has been in {@code room} */
    public boolean isVisited(String room) {
        return visited.contains(room);
    }

    // ==========================================
    // ITEMS
    // ==========================================

    /** @return the items lying in {@code room}, in the order they were added */
    public List<String> itemsIn(String room) {
        placeItems();
        List<String> out = new ArrayList<>();
        for (Item it : items) if (room != null && room.equals(itemPlaces.get(it.name))) out.add(it.name);
        return out;
    }

    /** @return the items the player carries */
    public List<String> inventory() {
        return itemsIn(CARRIED);
    }

    /** Picks an item up from the current room. @return {@code false} if it isn't here */
    public boolean take(String item) {
        if (!itemsIn(currentRoom).contains(item)) return false;
        itemPlaces.put(item, CARRIED);
        if (!movedItems.contains(item)) movedItems.add(item);
        for (WorldListener l : listeners()) l.itemTaken(item);
        return true;
    }

    /** Puts a carried item down in the current room. @return {@code false} if it isn't carried */
    public boolean drop(String item) {
        if (!inventory().contains(item)) return false;
        itemPlaces.put(item, currentRoom);
        for (WorldListener l : listeners()) l.itemDropped(item, currentRoom);
        return true;
    }

    /** @return {@code true} once the item has been picked up */
    public boolean isMoved(String item) {
        return movedItems.contains(item);
    }

    /** @return the item called {@code name}, or {@code null} */
    public Item item(String name) {
        for (Item it : items) if (it.name.equals(name)) return it;
        return null;
    }

    // ==========================================
    // VARIABLES
    // ==========================================

    /** Sets a game variable: text, a number or a flag. */
    public void set(String key, Object value) {
        if (value == null) variables.remove(key);
        else variables.put(key, String.valueOf(value));
    }

    /** @return the variable as text, or {@code null} */
    public String getString(String key) {
        return variables.get(key);
    }

    /** @return the variable as a number, or 0 */
    public int getInt(String key) {
        try {
            return Integer.parseInt(variables.getOrDefault(key, "0").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** @return the variable as a flag, or {@code false} */
    public boolean getBool(String key) {
        return Boolean.parseBoolean(variables.get(key));
    }

    // ==========================================
    // DESCRIBING
    // ==========================================

    /** Tells the player where they are, as LOOK does. */
    public void describeCurrentRoom() {
        say(describe(currentRoomComponent(), false));
    }

    private String describe(RoomComponent room, boolean firstVisit) {
        if (room == null) return "";
        StringBuilder text = new StringBuilder(room.description == null ? "" : room.description.trim());
        String extra = firstVisit ? room.firstVisitText : room.laterVisitText;
        appendParagraph(text, extra);
        String described = text.toString();
        Scene scene = EngineContext.getActiveScene();
        if (scene != null) {
            for (GameObject obj : new ArrayList<>(scene.getAllGameObjectsFlat())) {
                for (ScriptObject s : new ArrayList<>(obj.getGameObjectScripts())) {
                    if (s instanceof RoomDescriber) described = ((RoomDescriber) s).describe(this, described);
                }
            }
        }
        StringBuilder full = new StringBuilder(described);
        for (String name : itemsIn(currentRoom)) {
            Item it = item(name);
            boolean initial = !isMoved(name) && it.initialText != null && !it.initialText.isBlank();
            appendParagraph(full, initial ? it.initialText : it.roomText);
        }
        return full.toString();
    }

    private static void appendParagraph(StringBuilder text, String paragraph) {
        if (paragraph == null || paragraph.isBlank()) return;
        if (text.length() > 0) text.append("\n\n");
        text.append(paragraph.trim());
    }

    /** Says something in the story log (through the command processor if there is one). */
    public void say(String text) {
        CommandProcessor p = find(CommandProcessor.class);
        if (p != null) {
            p.say(text);
            return;
        }
        UIStoryLogComponent log = find(UIStoryLogComponent.class);
        if (log != null) log.log().narrate(text);
        else EngineLog.info("[Story] " + text);
    }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {}

    @Override
    public void onPlayStarted(Scene scene) {
        placeItems();
        registerCommands();
        RoomComponent room = roomIn(scene);
        if (room != null) enter(room);
        else if (startRoom != null && !startRoom.isBlank()) goTo(startRoom);
    }

    @Override
    public void onSceneLoaded(Scene scene) {
        registerCommands();
        RoomComponent room = roomIn(scene);
        if (room != null) enter(room);
    }

    /** After {@code GameSave.load}: walk back into the saved room. */
    @Override
    public void onLoaded() {
        placed = true;
        placeItems();
        if (currentRoom != null && !currentRoom.isBlank()) goTo(currentRoom);
    }

    private void enter(RoomComponent room) {
        currentRoom = room.roomName;
        boolean first = !visited.contains(currentRoom);
        if (first) visited.add(currentRoom);
        say(describe(room, first));
        for (WorldListener l : listeners()) l.roomEntered(currentRoom, first);
        CommandProcessor p = find(CommandProcessor.class);
        if (p != null) p.notifyChanged();
    }

    /** Puts items where they start, once, unless a save already placed them. */
    private void placeItems() {
        if (itemPlaces == null) itemPlaces = new HashMap<>();
        if (visited == null) visited = new ArrayList<>();
        if (variables == null) variables = new HashMap<>();
        if (movedItems == null) movedItems = new ArrayList<>();
        for (Item it : items) itemPlaces.putIfAbsent(it.name, it.startRoom);
        placed = true;
    }

    private void registerCommands() {
        CommandProcessor p = find(CommandProcessor.class);
        if (p != null) WorldCommands.install(this, p);
    }

    // ==========================================
    // HELPERS
    // ==========================================

    private Room room(String name) {
        for (Room r : rooms) if (r.name.equals(name)) return r;
        return null;
    }

    private static RoomComponent roomIn(Scene scene) {
        if (scene == null) return null;
        for (GameObject obj : new ArrayList<>(scene.getAllGameObjectsFlat())) {
            RoomComponent r = obj.GetComponent(RoomComponent.class);
            if (r != null) return r;
        }
        return null;
    }

    private static <T extends ScriptObject> T find(Class<T> type) {
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return null;
        for (GameObject obj : new ArrayList<>(scene.getAllGameObjectsFlat())) {
            T found = obj.GetComponent(type);
            if (found != null) return found;
        }
        return null;
    }
}
