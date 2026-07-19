package engine;

import com.google.gson.*;
import java.lang.reflect.Type;
import java.io.File;
import java.nio.file.Files;
import java.io.IOException;

public class ScriptObjectAdapter implements JsonSerializer<ScriptObject>, JsonDeserializer<ScriptObject> {

    /**
     * A custom ClassLoader that forces the JVM to read the fresh .class files from the disk
     * rather than using the outdated versions cached in memory.
     * 
     * <p>Only a single instance is kept at any time to prevent Metaspace leaks
     * from repeatedly creating new class loaders. Call {@link #reload()} after
     * recompilation to discard the old loader and create a fresh one.</p>
     */
    private static class ScriptClassLoader extends ClassLoader {
        
        private static volatile ScriptClassLoader instance = new ScriptClassLoader();

        /**
         * Returns the shared class loader instance.
         */
        public static ScriptClassLoader getInstance() {
            return instance;
        }

        /**
         * Discards the current class loader and creates a new one.
         * All previously loaded classes become eligible for garbage collection.
         */
        public static void reload() {
            instance = new ScriptClassLoader();
        }

        @Override
        public Class<?> findClass(String name) throws ClassNotFoundException {
            // Only force custom loading for scripts; let Java handle standard libraries natively
            if (name.startsWith("userScripts.") || name.startsWith("playerScripts.")) {
                try {
                    String path = "bin/" + name.replace('.', '/') + ".class";
                    File file = new File(path);
                    if (file.exists()) {
                        byte[] bytes = Files.readAllBytes(file.toPath());
                        // Define the class fresh from the new bytes
                        return defineClass(name, bytes, 0, bytes.length);
                    }
                } catch (IOException e) {
                    throw new ClassNotFoundException("Could not read class file for " + name, e);
                }
            }
            throw new ClassNotFoundException(name);
        }
    }
    
    /**
     * Discards the current class loader and creates a fresh one.
     * Call this after recompiling user scripts so that subsequent
     * deserialization picks up the latest bytecode.
     */
    public static void reloadClassLoader() {
        ScriptClassLoader.reload();
    }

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
            // Use the shared class loader to grab the freshest compiled version
            ScriptClassLoader loader = ScriptClassLoader.getInstance();
            Class<?> clazz = loader.loadClass(className);
            return context.deserialize(data, clazz);
        } catch (ClassNotFoundException e) {
            throw new JsonParseException("Unknown element type: " + className, e);
        }
    }
}