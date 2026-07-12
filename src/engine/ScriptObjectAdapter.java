package engine;

import com.google.gson.*;
import java.lang.reflect.Type;

public class ScriptObjectAdapter implements JsonSerializer<ScriptObject>, JsonDeserializer<ScriptObject> {

    @Override
    public JsonElement serialize(ScriptObject src, Type typeOfSrc, JsonSerializationContext context) {
        JsonObject result = new JsonObject();
        // Save the actual class name so we know what to rebuild later
        result.addProperty("className", src.getClass().getName());
        // Save the actual properties of the script
        result.add("data", context.serialize(src, src.getClass()));
        return result;
    }

    @Override
    public ScriptObject deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
        JsonObject jsonObject = json.getAsJsonObject();
        String className = jsonObject.get("className").getAsString();
        JsonElement data = jsonObject.get("data");

        try {
            // Rebuild the specific class using the saved name
            Class<?> clazz = Class.forName(className);
            return context.deserialize(data, clazz);
        } catch (ClassNotFoundException e) {
            throw new JsonParseException("Unknown element type: " + className, e);
        }
    }
}
