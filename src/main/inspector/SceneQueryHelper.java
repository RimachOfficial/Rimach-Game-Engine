package main.inspector;

import engine.GameObject;
import engine.ScriptObject;
import java.lang.reflect.Field;
import javax.swing.JComboBox;
import main.Main;

/**
 * Static helpers for building scene-aware dropdown selectors used in the inspector.
 * <p>
 * Extracted from {@link DynamicFieldPanel} to separate scene traversal concerns
 * from field UI construction. These methods build JComboBox dropdowns populated
 * with GameObjects or ScriptObject components from the active scene.
 * </p>
 */
public final class SceneQueryHelper {

    private SceneQueryHelper() {}

    /**
     * Builds a JComboBox dropdown listing all GameObjects in the active scene
     * and binds it to the given GameObject-typed field.
     */
    public static JComboBox<String> buildGameObjectDropdown(Field field, ScriptObject scriptInstance) {
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        names.add("(None)");

        if (Main.activeScene != null) {
            collectAllNames(Main.activeScene.GetGameObjects(), names);
        }

        String[] items = names.toArray(new String[0]);
        JComboBox<String> combo = new JComboBox<>(items);

        // Select the current value
        try {
            GameObject current = (GameObject) field.get(scriptInstance);
            if (current != null) {
                combo.setSelectedItem(current.Get_GameObjectName());
            } else {
                combo.setSelectedItem("(None)");
            }
        } catch (Exception e) {
            combo.setSelectedItem("(None)");
        }

        combo.addActionListener(e -> {
            try {
                String selected = (String) combo.getSelectedItem();
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    GameObject obj = Main.activeScene.findGameObject(selected);
                    if (obj != null) {
                        field.set(scriptInstance, obj);
                    }
                }
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        });

        return combo;
    }

    /**
     * Builds a JComboBox dropdown listing all ScriptObject instances of the specified
     * type (e.g. UILabelComponent) found on any GameObject in the active scene.
     */
    public static JComboBox<String> buildScriptComponentDropdown(Field field, ScriptObject scriptInstance,
            Class<? extends ScriptObject> componentType) {
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();
        entries.add("(None)");

        if (Main.activeScene != null) {
            collectAllComponentsOfType(Main.activeScene.GetGameObjects(), componentType, entries);
        }

        String[] items = entries.toArray(new String[0]);
        JComboBox<String> combo = new JComboBox<>(items);

        // Select the current value
        try {
            ScriptObject current = (ScriptObject) field.get(scriptInstance);
            if (current != null) {
                String label = findComponentLabel(current, Main.activeScene.GetGameObjects());
                if (label != null) {
                    combo.setSelectedItem(label);
                } else {
                    combo.setSelectedItem("(None)");
                }
            } else {
                combo.setSelectedItem("(None)");
            }
        } catch (Exception e) {
            combo.setSelectedItem("(None)");
        }

        combo.addActionListener(e -> {
            try {
                String selected = (String) combo.getSelectedItem();
                if (selected == null || selected.equals("(None)")) {
                    field.set(scriptInstance, null);
                } else if (Main.activeScene != null) {
                    // Parse "GameObjectName:ComponentType" back to find the actual component
                    String objName = selected.substring(0, selected.lastIndexOf(':'));
                    GameObject obj = Main.activeScene.findGameObject(objName);
                    if (obj != null) {
                        ScriptObject comp = obj.GetComponent(componentType);
                        field.set(scriptInstance, comp);
                    }
                }
                if (Main.activeScene != null) {
                    Main.activeScene.markDirty();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        });

        return combo;
    }

    /**
     * Recursively scans all GameObjects in the hierarchy and collects display labels
     * for every component that is assignable to the given type.
     * Labels are formatted as "GameObjectName:ComponentType".
     */
    public static void collectAllComponentsOfType(java.util.ArrayList<GameObject> objects,
            Class<? extends ScriptObject> componentType, java.util.ArrayList<String> entries) {
        if (objects == null) return;
        for (GameObject obj : objects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (componentType.isInstance(script)) {
                    entries.add(obj.Get_GameObjectName() + ":" + componentType.getSimpleName());
                }
            }
            collectAllComponentsOfType(obj.getChildren(), componentType, entries);
        }
    }

    /**
     * Finds the display label for a specific component instance by scanning the scene hierarchy.
     * Returns "GameObjectName:ComponentType" or null if not found.
     */
    public static String findComponentLabel(ScriptObject target, java.util.ArrayList<GameObject> objects) {
        if (objects == null) return null;
        for (GameObject obj : objects) {
            for (ScriptObject script : obj.getGameObjectScripts()) {
                if (script == target) {
                    return obj.Get_GameObjectName() + ":" + target.getClass().getSimpleName();
                }
            }
            String found = findComponentLabel(target, obj.getChildren());
            if (found != null) return found;
        }
        return null;
    }

    /**
     * Recursively collects all GameObject names from a hierarchy into the given list.
     */
    public static void collectAllNames(java.util.ArrayList<GameObject> objects, java.util.ArrayList<String> names) {
        for (GameObject obj : objects) {
            names.add(obj.Get_GameObjectName());
            collectAllNames(obj.getChildren(), names);
        }
    }
}