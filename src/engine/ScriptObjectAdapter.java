package engine;

import com.google.gson.*;
import java.lang.reflect.Type;

public class ScriptObjectAdapter implements JsonSerializer<ScriptObject>, JsonDeserializer<ScriptObject> {

    @Override
    public JsonElement serialize(ScriptObject src, Type typeOfSrc, JsonSerializationContext context) {
        JsonObject result = new JsonObject();
        result.addProperty("className", src.getClass().getName());
        result.add("data", context.serialize(src, src.getClass()));
        return result;
    }

    @Override
    public ScriptObject deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
        JsonObject jsonObject = json.getAsJsonObject();
        String className = jsonObject.get("className").getAsString();
        JsonElement data = jsonObject.get("data");

        try {
            Class<?> clazz = Class.forName(className);
            return context.deserialize(data, clazz);
        } catch (ClassNotFoundException e) {
            throw new JsonParseException("Unknown element type: " + className, e);
        }
    }
}
