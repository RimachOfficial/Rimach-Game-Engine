package engine;

import com.google.gson.*;
import java.lang.reflect.Type;
import java.io.File;
import java.nio.file.Files;
import java.io.IOException;

/**
 * Custom Gson serialization adapter for {@link ScriptObject} implementations.
 * <p>
 * Serializes ScriptObjects by storing the fully-qualified class name alongside
 * the serialized field data, enabling polymorphic deserialization. On
 * deserialization, uses a custom {@link ScriptClassLoader} to load the freshest
 * compiled class files from disk, supporting hot-reload of user scripts.
 * </p>
 *
 * <p>Usage with Gson:
 * <pre>{@code
 * Gson gson = new GsonBuilder()
 *     .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
 *     .create();
 * }</pre>
 * </p>
 *
 * <p>JSON format:
 * <pre>{@code
 * {
 *   "className": "userScripts.PlayerController",
 *   "data": { ... field values ... }
 * }
 * }</pre>
 * </p>
 */
public class ScriptObjectAdapter implements JsonSerializer<ScriptObject>, JsonDeserializer<ScriptObject> {

    /**
     * A custom ClassLoader that forces the JVM to read the fresh .class files from the disk
     * rather than using the outdated versions cached in memory.
     * 
     * <p>Only a single instance is kept at any time to prevent Metaspace leaks
     * from repeatedly creating new class loaders. Call {@link #reload()} after
     * recompilation to discard the old loader and create a fresh one.</p>
     * 
     * <p>CRITICAL: This loader overrides {@code loadClass} (not just {@code findClass})
     * so that script classes are always loaded from disk, bypassing the parent
     * (application) class loader which may hold stale definitions from a previous
     * compile cycle.</p>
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

        /**
         * Override loadClass (not findClass) so that script packages are always
         * loaded from the fresh .class files on disk.  The default loadClass
         * implementation delegates to the parent first, which would return the
         * stale version already cached by the application class loader.
         */
        @Override
        public Class<?> loadClass(String name) throws ClassNotFoundException {
            // Only intercept script packages; everything else delegates normally
            if (name.startsWith("userScripts.") || name.startsWith("playerScripts.")) {
                // Check if this loader has already defined this class
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    return loaded;
                }
                
                // First, try loading from the filesystem (bin/ directory) for hot-reload
                try {
                    String dir = scriptClassDir;
                    File file = dir == null || dir.isEmpty() ? null
                            : new File(dir, name.replace('.', '/') + ".class");
                    if (file != null && file.exists()) {
                        byte[] bytes = Files.readAllBytes(file.toPath());
                        // Define the class fresh from the new bytes
                        return defineClass(name, bytes, 0, bytes.length);
                    }
                } catch (IOException e) {
                    // Fall through to parent classloader
                }
                
                // Not found on filesystem — delegate to parent classloader (JAR/classpath).
                // This ensures exported builds work from any working directory and
                // when the class is bundled inside a jpackage app image.
                return super.loadClass(name);
            }
            
            // For all other classes, use the normal parent-first delegation
            return super.loadClass(name);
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

    /** Folder the editor compiles scripts into (hot reload); empty = always use the built classes. */
    private static volatile String scriptClassDir = "bin";

    /** @return the folder scripts are hot-reloaded from */
    public static String getScriptClassDir() {
        return scriptClassDir;
    }

    /**
     * Sets the folder scripts are hot-reloaded from, and starts a fresh class
     * loader. Tests set it to "" so scenes they load use the classes they
     * were built with.
     */
    public static void setScriptClassDir(String dir) {
        scriptClassDir = dir;
        ScriptClassLoader.reload();
    }

    // ==========================================
    // COLOR ADAPTER — hex #AARRGGBB serialization
    // ==========================================

    /**
     * Gson adapter for {@link java.awt.Color} that serializes to/from a hex string
     * in {@code #AARRGGBB} format. This avoids Gson's default object-array
     * representation which produces unreadable JSON and can fail on deserialization.
     * <p>
     * Example: {@code Color.RED} becomes {@code "#FFFF0000"}.
     * </p>
     */
    public static final class ColorAdapter implements JsonSerializer<java.awt.Color>, JsonDeserializer<java.awt.Color> {
        private static final String HEX_PREFIX = "#";

        @Override
        public JsonElement serialize(java.awt.Color src, Type typeOfSrc, JsonSerializationContext context) {
            return new JsonPrimitive(String.format("%s%02X%02X%02X%02X",
                HEX_PREFIX, src.getAlpha(), src.getRed(), src.getGreen(), src.getBlue()));
        }

        @Override
        public java.awt.Color deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
                throws JsonParseException {
            String hex = json.getAsString();
            if (!hex.startsWith(HEX_PREFIX)) {
                throw new JsonParseException("Invalid Color hex: " + hex + " (expected #RRGGBB or #AARRGGBB)");
            }
            try {
                // Support both #RRGGBB (7 chars) and #AARRGGBB (9 chars)
                if (hex.length() == 9) {
                    int argb = Integer.parseUnsignedInt(hex.substring(1), 16);
                    int alpha = (argb >> 24) & 0xFF;
                    int red   = (argb >> 16) & 0xFF;
                    int green = (argb >> 8) & 0xFF;
                    int blue  = argb & 0xFF;
                    return new java.awt.Color(red, green, blue, alpha);
                } else if (hex.length() == 7) {
                    int rgb = Integer.parseUnsignedInt(hex.substring(1), 16);
                    return new java.awt.Color(rgb);
                } else {
                    throw new JsonParseException("Invalid Color hex length: " + hex + " (expected 7 or 9 chars with #)");
                }
            } catch (NumberFormatException e) {
                throw new JsonParseException("Invalid Color hex: " + hex, e);
            }
        }
    }

    // ==========================================
    // FACTORY — Single source of truth for Gson
    // ==========================================

    /**
     * Returns a Gson instance pre-configured with all engine serialization adapters.
     * <p>
     * All code in the engine that needs to serialize/deserialize GameObjects or
     * Scenes should call this method (or {@link #createGson(boolean)} for pretty
     * printing) rather than constructing a {@code GsonBuilder} directly.
     * This ensures every adapter is always registered, preventing reflection
     * crashes like the {@code java.awt.Color} module-access issue.
     * </p>
     */
    public static Gson createGson() {
        return new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .registerTypeAdapter(java.awt.Color.class, new ColorAdapter())
                .create();
    }

    /**
     * Returns a Gson instance, optionally with pretty printing enabled.
     *
     * @param prettyPrint  {@code true} to enable pretty printing (for scene files)
     */
    public static Gson createGson(boolean prettyPrint) {
        GsonBuilder builder = new GsonBuilder()
                .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
                .registerTypeAdapter(java.awt.Color.class, new ColorAdapter());
        if (prettyPrint) {
            builder.setPrettyPrinting();
        }
        return builder.create();
    }

    /**
     * Settings in a scene file that the loaded class has no field for, by
     * component. This happens when the editor opens a scene with scripts
     * compiled from an older version (bin/ before Play recompiles them):
     * the settings are kept and written back on the next save, so Play and
     * Ctrl+S never drop them.
     */
    private static final java.util.Map<ScriptObject, JsonObject> UNKNOWN_SETTINGS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static void rememberUnknownSettings(ScriptObject script, Class<?> clazz, JsonElement data) {
        if (script == null || data == null || !data.isJsonObject()) return;
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (java.lang.reflect.Modifier.isStatic(mod) || java.lang.reflect.Modifier.isTransient(mod)) continue;
                com.google.gson.annotations.SerializedName sn = f.getAnnotation(com.google.gson.annotations.SerializedName.class);
                known.add(sn != null ? sn.value() : f.getName());
                if (sn != null) known.addAll(java.util.Arrays.asList(sn.alternate()));
            }
        }
        JsonObject unknown = null;
        for (java.util.Map.Entry<String, JsonElement> e : data.getAsJsonObject().entrySet()) {
            if (known.contains(e.getKey())) continue;
            if (unknown == null) unknown = new JsonObject();
            unknown.add(e.getKey(), e.getValue().deepCopy());
        }
        if (unknown != null) UNKNOWN_SETTINGS.put(script, unknown);
    }

    @Override
    public JsonElement serialize(ScriptObject src, Type typeOfSrc, JsonSerializationContext context) {
        JsonObject result = new JsonObject();
        result.addProperty("className", src.getClass().getName());
        JsonElement data = context.serialize(src, src.getClass());
        // Settings this class doesn't know (read from a newer file) are written back unchanged
        JsonObject unknown = UNKNOWN_SETTINGS.get(src);
        if (unknown != null && data.isJsonObject()) {
            for (java.util.Map.Entry<String, JsonElement> e : unknown.entrySet()) {
                if (!data.getAsJsonObject().has(e.getKey())) data.getAsJsonObject().add(e.getKey(), e.getValue().deepCopy());
            }
        }
        result.add("data", data);
        java.util.Map<String, String> refs = ComponentReferences.referencesOf(src);
        if (!refs.isEmpty()) {
            JsonObject refsJson = new JsonObject();
            new java.util.TreeMap<>(refs).forEach(refsJson::addProperty);
            result.add(ComponentReferences.REFS_KEY, refsJson);
        }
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
            ScriptObject script = context.deserialize(data, clazz);
            rememberUnknownSettings(script, clazz, data);
            JsonElement refs = jsonObject.get(ComponentReferences.REFS_KEY);
            if (refs != null && refs.isJsonObject()) {
                java.util.Map<String, String> byField = new java.util.HashMap<>();
                for (java.util.Map.Entry<String, JsonElement> e : refs.getAsJsonObject().entrySet()) {
                    byField.put(e.getKey(), e.getValue().getAsString());
                }
                ComponentReferences.recordLoaded(script, byField);
            }
            return script;
        } catch (ClassNotFoundException e) {
            throw new JsonParseException("Unknown element type: " + className, e);
        }
    }
}
