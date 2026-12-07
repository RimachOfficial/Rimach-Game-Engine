package engine.save;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonElement;

import engine.EngineLog;
import engine.GameObject;
import engine.ScriptObject;

/**
 * Saves and loads the state of game objects from scripts. This is the
 * player's save game, separate from the scene files the editor writes.
 *
 * <pre>{@code
 * GameSave.save("name", player);              // keep what the player typed
 * if (GameSave.hasSave(player)) GameSave.load(player);   // next time the game opens
 * }</pre>
 *
 * <p>Values are read from the fields of the object's scripts (any non-static,
 * non-transient field) and matched back by object name, script class and
 * field name, so a freshly loaded scene can load them. Field types must be
 * ones Gson can write and read: strings, numbers, booleans, lists, maps and
 * simple classes of those.</p>
 *
 * <p>Each slot is one file, {@code <directory>/<slot>.json} (default
 * {@code saves/save.json}). The file is read on first use; after that memory
 * is the truth, and every save hands the write to a background thread.</p>
 */
public final class GameSave {

    private static final Gson GSON = new Gson();
    private static final SaveWriter WRITER = new SaveWriter();

    private static String directory = "saves";
    private static String slotName = "save";
    private static SaveSlot slot;
    /** Slots read so far, by file, so switching back never reads a file a pending write is about to replace. */
    private static final Map<Path, SaveSlot> openSlots = new java.util.HashMap<>();

    private GameSave() {}

    /** Sets the folder save files go in (default {@code saves}). */
    public static synchronized void setDirectory(String dir) {
        directory = dir != null && !dir.isEmpty() ? dir : "saves";
        slot = null;
    }

    /** Switches to another save slot (default {@code save}). */
    public static synchronized void useSlot(String name) {
        slotName = name != null && !name.isEmpty() ? name : "save";
        slot = null;
    }

    /** @return the slot in use */
    public static synchronized String currentSlot() {
        return slotName;
    }

    /**
     * Saves one field of an object: the field {@code field} of the first of
     * its scripts that has one.
     *
     * @return {@code false} (and nothing is saved) if the object is null or
     *         none of its scripts has that field
     */
    public static synchronized boolean save(String field, GameObject obj) {
        if (obj == null || field == null) return false;
        for (ScriptObject script : obj.getGameObjectScripts()) {
            Field f = findField(script.getClass(), field);
            if (f != null) {
                if (!store(slot().valuesFor(obj.Get_GameObjectName()), script, f)) return false;
                writeSlot();
                return true;
            }
        }
        EngineLog.info("[GameSave] " + obj.Get_GameObjectName() + " has no script with a field \"" + field + "\"");
        return false;
    }

    /**
     * Saves every field of every script on an object.
     *
     * @return {@code false} if the object is null
     */
    public static synchronized boolean save(GameObject obj) {
        if (obj == null) return false;
        Map<String, JsonElement> values = slot().valuesFor(obj.Get_GameObjectName());
        for (ScriptObject script : obj.getGameObjectScripts()) {
            for (Field f : savedFields(script.getClass())) store(values, script, f);
        }
        writeSlot();
        return true;
    }

    /**
     * Writes the saved values back into the object's scripts, and tells each
     * script that got values ({@link LoadListener#onLoaded()}).
     *
     * @return {@code true} if anything was saved for this object
     */
    public static boolean load(GameObject obj) {
        List<LoadListener> told = new ArrayList<>();
        synchronized (GameSave.class) {
            if (obj == null) return false;
            Map<String, JsonElement> values = slot().values(obj.Get_GameObjectName());
            if (values == null) return false;
            for (ScriptObject script : obj.getGameObjectScripts()) {
                boolean got = false;
                for (Field f : savedFields(script.getClass())) {
                    JsonElement value = values.get(key(script, f));
                    if (value == null) continue;
                    try {
                        f.set(script, GSON.fromJson(value, f.getGenericType()));
                        got = true;
                    } catch (IllegalAccessException | RuntimeException e) {
                        EngineLog.info("[GameSave] Could not load " + key(script, f) + ": " + e.getMessage());
                    }
                }
                if (got && script instanceof LoadListener) told.add((LoadListener) script);
            }
        }
        for (LoadListener l : told) {   // outside the lock: listeners may save again
            try {
                l.onLoaded();
            } catch (RuntimeException e) {
                EngineLog.info("[GameSave] " + l.getClass().getSimpleName() + ".onLoaded failed: " + e);
            }
        }
        return true;
    }

    /** @return {@code true} if anything is saved for this object in the current slot */
    public static synchronized boolean hasSave(GameObject obj) {
        return obj != null && slot().has(obj.Get_GameObjectName());
    }

    /** Forgets everything saved for this object in the current slot. */
    public static synchronized void delete(GameObject obj) {
        if (obj == null || !slot().has(obj.Get_GameObjectName())) return;
        slot().remove(obj.Get_GameObjectName());
        writeSlot();
    }

    /** Waits until every save so far is written to disk (before quitting, and in tests). */
    public static void flush() {
        WRITER.flush();
    }

    /**
     * Drops the slot from memory, so the next call reads its file again, as
     * a game that was closed and opened would.
     */
    public static synchronized void forgetMemory() {
        flush();
        slot = null;
        openSlots.clear();
    }

    // ==========================================
    // INTERNALS
    // ==========================================

    private static SaveSlot slot() {
        if (slot == null) slot = openSlots.computeIfAbsent(
            Paths.get(directory, slotName + ".json").toAbsolutePath(), SaveSlot::open);
        return slot;
    }

    private static void writeSlot() {
        SaveSlot s = slot();
        WRITER.write(s.file(), s.toJson());
    }

    private static boolean store(Map<String, JsonElement> values, ScriptObject script, Field f) {
        try {
            values.put(key(script, f), GSON.toJsonTree(f.get(script), f.getGenericType()));
            return true;
        } catch (IllegalAccessException | RuntimeException e) {
            EngineLog.info("[GameSave] Could not save " + key(script, f) + ": " + e.getMessage());
            return false;
        }
    }

    private static String key(ScriptObject script, Field f) {
        return script.getClass().getName() + "." + f.getName();
    }

    private static Field findField(Class<?> type, String name) {
        for (Field f : savedFields(type)) if (f.getName().equals(name)) return f;
        return null;
    }

    /** Non-static, non-transient fields of a class and its superclasses, made accessible. */
    private static List<Field> savedFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                int m = f.getModifiers();
                if (Modifier.isStatic(m) || Modifier.isTransient(m) || f.isSynthetic()) continue;
                try {
                    f.setAccessible(true);
                } catch (RuntimeException e) {
                    continue;
                }
                fields.add(f);
            }
        }
        return fields;
    }
}
