package engine;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps references between components (for example a menu's {@code startButton})
 * pointing at the same component when a scene is saved and opened again.
 * <p>
 * A component is found by where it sits in the scene: the index of each object
 * from the root down, then the index of the component on its object, as in
 * {@code "0/2#1"}. Saving writes that location next to the field
 * ({@code "refs": {"startButton": "0/2#1"}}); opening looks the location up
 * again. Locations are only collected while a scene is being saved or opened,
 * on the thread doing it, so copy, paste and prefabs are not affected.
 * </p>
 */
public final class ComponentReferences {

    /** Key of the field-to-location map written next to a component's data. */
    public static final String REFS_KEY = "refs";

    private static final ThreadLocal<Map<ScriptObject, String>> SAVING = new ThreadLocal<>();
    private static final ThreadLocal<Map<ScriptObject, Map<String, String>>> OPENING = new ThreadLocal<>();

    private ComponentReferences() {}

    // ==========================================
    // SAVING
    // ==========================================

    /** Starts a save: every component of the scene gets its location. */
    public static void beginSave(Scene scene) {
        Map<ScriptObject, String> paths = new IdentityHashMap<>();
        List<GameObject> roots = scene.GetGameObjects();
        if (roots != null) {
            for (int i = 0; i < roots.size(); i++) collect(roots.get(i), String.valueOf(i), paths);
        }
        SAVING.set(paths);
    }

    /** Ends a save started with {@link #beginSave(Scene)}. */
    public static void endSave() {
        SAVING.remove();
    }

    private static void collect(GameObject obj, String path, Map<ScriptObject, String> paths) {
        List<ScriptObject> scripts = obj.getGameObjectScripts();
        for (int s = 0; s < scripts.size(); s++) paths.put(scripts.get(s), path + "#" + s);
        List<GameObject> children = obj.getChildren();
        for (int c = 0; c < children.size(); c++) collect(children.get(c), path + "/" + c, paths);
    }

    /**
     * The locations of the components the given component refers to, by field
     * name, or an empty map when no save is running.
     */
    public static Map<String, String> referencesOf(ScriptObject src) {
        Map<String, String> out = new HashMap<>();
        Map<ScriptObject, String> paths = SAVING.get();
        if (paths == null) return out;
        for (Field field : referenceFields(src.getClass())) {
            try {
                Object value = field.get(src);
                String path = value == null ? null : paths.get(value);
                if (path != null) out.put(field.getName(), path);
            } catch (IllegalAccessException e) {
                // a field that can't be read is saved by content only
            }
        }
        return out;
    }

    // ==========================================
    // OPENING
    // ==========================================

    /** Starts an open: the references read from the file are remembered until {@link #endOpen()}. */
    public static void beginOpen() {
        OPENING.set(new IdentityHashMap<>());
    }

    /** Ends an open started with {@link #beginOpen()}. */
    public static void endOpen() {
        OPENING.remove();
    }

    /** Remembers the references read for one component, while an open is running. */
    public static void recordLoaded(ScriptObject script, Map<String, String> refs) {
        Map<ScriptObject, Map<String, String>> loaded = OPENING.get();
        if (loaded != null && script != null && !refs.isEmpty()) loaded.put(script, refs);
    }

    /** The location saved for a component's field, or null when the file had none. */
    public static String loadedReference(ScriptObject script, String fieldName) {
        Map<ScriptObject, Map<String, String>> loaded = OPENING.get();
        if (loaded == null) return null;
        Map<String, String> refs = loaded.get(script);
        return refs == null ? null : refs.get(fieldName);
    }

    /** The component at a location such as {@code "0/2#1"}, or null when there is none. */
    public static ScriptObject find(Scene scene, String path) {
        if (path == null || scene.GetGameObjects() == null) return null;
        int hash = path.indexOf('#');
        if (hash < 0) return null;
        try {
            String[] steps = path.substring(0, hash).split("/");
            List<GameObject> level = scene.GetGameObjects();
            GameObject obj = null;
            for (String step : steps) {
                int i = Integer.parseInt(step);
                if (level == null || i < 0 || i >= level.size()) return null;
                obj = level.get(i);
                level = obj.getChildren();
            }
            int s = Integer.parseInt(path.substring(hash + 1));
            List<ScriptObject> scripts = obj.getGameObjectScripts();
            return s >= 0 && s < scripts.size() ? scripts.get(s) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Public, saved fields that hold a single component. */
    public static java.util.List<Field> referenceFields(Class<?> type) {
        java.util.List<Field> out = new java.util.ArrayList<>();
        for (Field field : type.getFields()) {
            int mod = field.getModifiers();
            if (Modifier.isStatic(mod) || Modifier.isTransient(mod)) continue;
            if (ScriptObject.class.isAssignableFrom(field.getType())) out.add(field);
        }
        return out;
    }
}
