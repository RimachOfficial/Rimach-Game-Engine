package engine.save;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import engine.EngineLog;

/**
 * One save slot: for each object name, the saved values keyed by
 * {@code <scriptClass>.<field>}. Read from its file once, then kept in memory;
 * the file follows memory through the {@link SaveWriter}.
 * <p>File layout: {@code {"objects": {"Player": {"game.PlayerData.name": "Macbeth"}}}}</p>
 */
final class SaveSlot {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<String, Map<String, JsonElement>> objects = new LinkedHashMap<>();

    private SaveSlot(Path file) {
        this.file = file;
    }

    /** Reads the slot's file, or starts empty if there is none or it can't be read. */
    static SaveSlot open(Path file) {
        SaveSlot slot = new SaveSlot(file);
        if (!Files.isRegularFile(file)) return slot;
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            JsonObject objs = root.has("objects") ? root.getAsJsonObject("objects") : new JsonObject();
            for (Map.Entry<String, JsonElement> o : objs.entrySet()) {
                Map<String, JsonElement> values = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> v : o.getValue().getAsJsonObject().entrySet()) {
                    values.put(v.getKey(), v.getValue());
                }
                slot.objects.put(o.getKey(), values);
            }
        } catch (IOException | RuntimeException e) {
            EngineLog.info("[GameSave] " + file + " can't be read, so the slot starts empty: " + e.getMessage());
            slot.objects.clear();
        }
        return slot;
    }

    Path file() { return file; }

    boolean has(String objectName) {
        return objects.containsKey(objectName);
    }

    /** The values saved for an object, or {@code null}. */
    Map<String, JsonElement> values(String objectName) {
        return objects.get(objectName);
    }

    /** The values of an object, made if missing. */
    Map<String, JsonElement> valuesFor(String objectName) {
        return objects.computeIfAbsent(objectName, k -> new LinkedHashMap<>());
    }

    void remove(String objectName) {
        objects.remove(objectName);
    }

    String toJson() {
        JsonObject objs = new JsonObject();
        for (Map.Entry<String, Map<String, JsonElement>> o : objects.entrySet()) {
            JsonObject values = new JsonObject();
            for (Map.Entry<String, JsonElement> v : o.getValue().entrySet()) values.add(v.getKey(), v.getValue());
            objs.add(o.getKey(), values);
        }
        JsonObject root = new JsonObject();
        root.add("objects", objs);
        return GSON.toJson(root);
    }
}
