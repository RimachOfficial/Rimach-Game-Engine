package testScripts;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import engine.GameObject;
import engine.ScriptObject;
import engine.save.GameSave;
import engine.save.LoadListener;

/**
 * Saving the state of game objects from scripts, separate from scene files:
 * {@code GameSave.save("name", player)}, {@code GameSave.load(player)} and
 * {@code GameSave.hasSave(player)}.
 */
public class TestGameSave {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;
    private File dir;

    public void run() {
        results.add("=== TestGameSave ===");
        dir = new File(System.getProperty("java.io.tmpdir"), "game_save_" + System.nanoTime());
        dir.mkdirs();
        try {
            testSaveThenLoadRestoresAField();
            testSavingOneFieldStoresOnlyThatField();
            testSavingAnObjectStoresAllItsFieldsButTransientOnes();
            testHasSave();
            testSavesSurviveARestart();
            testSlotsAreSeparate();
            testAnUnknownFieldStoresNothing();
            testLoadingAnUnsavedObjectChangesNothing();
            testListsMapsNumbersAndBooleansRoundTrip();
            testDeleteForgets();
            testLoadListenersAreCalled();
            testNoTempFileIsLeft();
            testACorruptSaveFileIsTreatedAsEmpty();
        } finally {
            GameSave.flush();
            GameSave.setDirectory("saves");
            deleteTree(dir);
        }
        results.add("TestGameSave: " + passed + " passed, " + failed + " failed");
    }

    public List<String> getResults() { return results; }

    private void check(boolean condition, String label) {
        if (condition) { results.add("  PASS: " + label); passed++; }
        else { results.add("  FAIL: " + label); failed++; }
    }

    // ==========================================
    // HELPERS
    // ==========================================

    /** A player script with a few kinds of fields. */
    public static final class PlayerData implements ScriptObject {
        public String name = "";
        public int gold;
        public boolean brave;
        public transient int frameCounter;
        public ArrayList<String> items = new ArrayList<>();
        public HashMap<String, String> flags = new HashMap<>();
        @Override public void Update(GameObject parent) {}
    }

    /** Another script on the same object. */
    public static final class Stats implements ScriptObject, LoadListener {
        public int health = 100;
        public transient int loadedCalls;
        @Override public void Update(GameObject parent) {}
        @Override public void onLoaded() { loadedCalls++; }
    }

    private static GameObject player(String name) {
        GameObject o = new GameObject(0, 0, name);
        o.Add_Script(new PlayerData());
        o.Add_Script(new Stats());
        return o;
    }

    private static PlayerData data(GameObject o) { return o.GetComponent(PlayerData.class); }
    private static Stats stats(GameObject o) { return o.GetComponent(Stats.class); }

    /** Starts each test on an empty slot of its own. */
    private void fresh(String slot) {
        GameSave.setDirectory(dir.getPath());
        GameSave.useSlot(slot);
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    // ==========================================
    // TESTS
    // ==========================================

    private void testSaveThenLoadRestoresAField() {
        fresh("field");
        GameObject p = player("Player");
        data(p).name = "Macbeth";
        check(GameSave.save("name", p), "save(\"name\", player) reports success");
        GameObject again = player("Player");
        check(GameSave.load(again), "load(player) finds the save");
        check("Macbeth".equals(data(again).name), "The name comes back into a fresh object of the same name");
    }

    private void testSavingOneFieldStoresOnlyThatField() {
        fresh("one_field");
        GameObject p = player("Player");
        data(p).name = "Banquo";
        data(p).gold = 7;
        GameSave.save("name", p);
        GameObject again = player("Player");
        GameSave.load(again);
        check("Banquo".equals(data(again).name), "The saved field is loaded");
        check(data(again).gold == 0, "Fields that were not saved keep their values");
    }

    private void testSavingAnObjectStoresAllItsFieldsButTransientOnes() {
        fresh("whole");
        GameObject p = player("Player");
        data(p).name = "Duncan";
        data(p).gold = 12;
        data(p).frameCounter = 99;
        stats(p).health = 40;
        check(GameSave.save(p), "save(player) stores the whole object");
        GameObject again = player("Player");
        GameSave.load(again);
        check("Duncan".equals(data(again).name) && data(again).gold == 12,
            "Every field of every script comes back");
        check(stats(again).health == 40, "Fields of the object's other scripts come back too");
        check(data(again).frameCounter == 0, "Transient fields are not saved");
    }

    private void testHasSave() {
        fresh("has");
        GameObject p = player("Player");
        check(!GameSave.hasSave(p), "Nothing is saved for a new object");
        GameSave.save("gold", p);
        check(GameSave.hasSave(p), "After a save, hasSave(player) is true");
        check(!GameSave.hasSave(player("Witch")), "Another object has no save");
    }

    private void testSavesSurviveARestart() {
        fresh("restart");
        GameObject p = player("Player");
        data(p).name = "Lady M";
        GameSave.save("name", p);
        GameSave.flush();
        check(new File(dir, "restart.json").isFile(), "The slot is written to <dir>/<slot>.json");
        GameSave.forgetMemory();   // as if the game was closed and opened again
        GameObject again = player("Player");
        check(GameSave.hasSave(again), "hasSave reads the file on a cold start");
        GameSave.load(again);
        check("Lady M".equals(data(again).name), "The value comes back from disk");
    }

    private void testSlotsAreSeparate() {
        fresh("slot_a");
        GameObject p = player("Player");
        data(p).gold = 1;
        GameSave.save("gold", p);
        GameSave.useSlot("slot_b");
        check(!GameSave.hasSave(p), "Another slot starts empty");
        data(p).gold = 2;
        GameSave.save("gold", p);
        GameSave.useSlot("slot_a");
        GameObject again = player("Player");
        GameSave.load(again);
        check(data(again).gold == 1, "Each slot keeps its own values");
    }

    private void testAnUnknownFieldStoresNothing() {
        fresh("unknown");
        GameObject p = player("Player");
        check(!GameSave.save("noSuchField", p), "Saving a field the object doesn't have fails");
        check(!GameSave.hasSave(p), "And stores nothing");
        check(!GameSave.save("name", null), "Saving a null object fails without throwing");
    }

    private void testLoadingAnUnsavedObjectChangesNothing() {
        fresh("unsaved");
        GameObject p = player("Player");
        data(p).name = "Fleance";
        check(!GameSave.load(p), "Loading an object with no save returns false");
        check("Fleance".equals(data(p).name), "And changes nothing");
    }

    private void testListsMapsNumbersAndBooleansRoundTrip() {
        fresh("types");
        GameObject p = player("Player");
        data(p).items.add("eye of newt");
        data(p).items.add("toe of frog");
        data(p).flags.put("poster", "defaced");
        data(p).gold = 15;
        data(p).brave = true;
        GameSave.save(p);
        GameSave.flush();
        GameSave.forgetMemory();
        GameObject again = player("Player");
        GameSave.load(again);
        check(data(again).items.equals(List.of("eye of newt", "toe of frog")), "Lists come back in order");
        check("defaced".equals(data(again).flags.get("poster")), "Maps come back");
        check(data(again).gold == 15 && data(again).brave, "Numbers and booleans come back");
    }

    private void testDeleteForgets() {
        fresh("delete");
        GameObject p = player("Player");
        GameSave.save(p);
        GameSave.delete(p);
        check(!GameSave.hasSave(p), "delete(player) forgets the save");
    }

    private void testLoadListenersAreCalled() {
        fresh("listener");
        GameObject p = player("Player");
        GameSave.save("health", p);
        GameObject again = player("Player");
        GameSave.load(again);
        check(stats(again).loadedCalls == 1, "A script that got values is told with onLoaded()");
    }

    private void testNoTempFileIsLeft() {
        fresh("temp");
        GameSave.save(player("Player"));
        GameSave.flush();
        File[] files = dir.listFiles((d, n) -> n.startsWith("temp"));
        check(files != null && files.length == 1 && files[0].getName().equals("temp.json"),
            "Only the slot file is left; the temp file is renamed into place");
    }

    private void testACorruptSaveFileIsTreatedAsEmpty() {
        try {
            Files.writeString(new File(dir, "broken.json").toPath(), "{ not json");
        } catch (java.io.IOException e) {
            check(false, "Could not write the broken file: " + e);
            return;
        }
        fresh("broken");
        GameObject p = player("Player");
        boolean threw = false;
        boolean has = true;
        try {
            has = GameSave.hasSave(p);
        } catch (RuntimeException e) {
            threw = true;
        }
        check(!threw && !has, "A corrupt save file is treated as an empty slot");
        check(GameSave.save("gold", p), "And the game can save over it");
    }
}
