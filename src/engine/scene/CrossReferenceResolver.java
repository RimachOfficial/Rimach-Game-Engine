package engine.scene;

import engine.ComponentReferences;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/**
 * Resolves ScriptObject-typed cross-references after scene deserialization.
 * <p>
 * When Gson deserializes a Scene, ScriptObject-typed fields (e.g.
 * {@code UILabelComponent scoreLabel}) are deserialized as detached copies.
 * This resolver scans every GameObject and its scripts, comparing field values
 * against actual scene component instances, and replaces detached copies with
 * the real references.
 * </p>
 */
public final class CrossReferenceResolver {

    private CrossReferenceResolver() {}

    /**
     * Resolves all cross-references in the given scene.
     *
     * @param scene the scene to resolve (must have its game objects populated)
     */
    public static void resolve(Scene scene) {
        if (scene.GetGameObjects() == null) return;
        resolveRecursive(scene, scene.GetGameObjects());
    }

    private static void resolveRecursive(Scene scene, ArrayList<GameObject> objects) {
        if (objects == null) return;
        for (GameObject obj : objects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                resolveFieldsForScript(script, scene);
            }
            resolveRecursive(scene, obj.getChildren());
        }
    }

    private static void resolveFieldsForScript(ScriptObject script, Scene scene) {
        Field[] fields = script.getClass().getFields();
        for (Field field : fields) {
            if (!ScriptObject.class.isAssignableFrom(field.getType())) continue;
            if (field.getType() == ArrayList.class) continue;

            try {
                ScriptObject detachedValue = (ScriptObject) field.get(script);
                if (detachedValue == null) continue;

                Class<?> targetType = detachedValue.getClass();
                // The saved location wins; files without one fall back to matching by content
                ScriptObject atPath = ComponentReferences.find(scene,
                        ComponentReferences.loadedReference(script, field.getName()));
                if (atPath != null && field.getType().isInstance(atPath)) {
                    field.set(script, atPath);
                    continue;
                }
                ScriptObject realComponent = findMatchingComponent(scene, targetType, detachedValue, script);

                if (realComponent != null) {
                    field.set(script, realComponent);
                }
            } catch (Exception e) {
                // Skip fields that can't be read
            }
        }
    }

    private static ScriptObject findMatchingComponent(Scene scene, Class<?> targetType,
                                                       ScriptObject detachedCopy, ScriptObject referrer) {
        return findMatchingRecursive(scene.GetGameObjects(), targetType, detachedCopy, referrer);
    }

    private static ScriptObject findMatchingRecursive(ArrayList<GameObject> objects,
                                                       Class<?> targetType, ScriptObject detachedCopy, ScriptObject referrer) {
        if (objects == null) return null;
        for (GameObject obj : objects) {
            // Components on the referrer's own object count too; only the referrer itself is skipped
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script == referrer) continue;
                if (targetType.isInstance(script)) {
                    if (fieldsMatch(script, detachedCopy)) {
                        return script;
                    }
                }
            }
            ScriptObject found = findMatchingRecursive(obj.getChildren(), targetType, detachedCopy, referrer);
            if (found != null) return found;
        }
        return null;
    }

    private static boolean fieldsMatch(ScriptObject candidate, ScriptObject detached) {
        Field[] fields = candidate.getClass().getFields();
        for (Field field : fields) {
            int mod = field.getModifiers();
            if (Modifier.isTransient(mod) || Modifier.isStatic(mod) || Modifier.isFinal(mod)) continue;
            if (ScriptObject.class.isAssignableFrom(field.getType())) continue;

            try {
                Object val1 = field.get(candidate);
                Object val2 = field.get(detached);
                if (val1 == null && val2 == null) continue;
                if (val1 == null || val2 == null) return false;
                if (!val1.equals(val2)) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }
}