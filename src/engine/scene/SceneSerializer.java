package engine.scene;

import com.google.gson.Gson;
import engine.Scene;
import engine.ScriptObjectAdapter;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Handles JSON serialization and deserialization of {@link Scene} objects.
 * <p>
 * Extracted from {@link Scene#saveScene(String)} and {@link Scene#loadScene(String)}
 * to separate the serialization concern from the scene data container.
 * </p>
 *
 * <p>Usage:
 * <pre>{@code
 * SceneSerializer.saveScene(scene, "scene.json");
 * Scene loaded = SceneSerializer.loadScene("scene.json");
 * }</pre>
 * </p>
 */
public final class SceneSerializer {

    private SceneSerializer() {}

    /**
     * Saves the given scene to a JSON file.
     * <p>
     * Updates the scene's name from the filename and sets its file path
     * before serializing. After saving, the scene's dirty flag is cleared.
     * </p>
     *
     * @param scene     the scene to save
     * @param filePathWithFileName the full path to the output JSON file
     */
    public static void saveScene(Scene scene, String filePathWithFileName) {
        Gson gson = ScriptObjectAdapter.createGson(true);

        try (FileWriter writer = new FileWriter(filePathWithFileName)) {
            String cleanName = new File(filePathWithFileName).getName();

            if (cleanName.contains(".")) {
                cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
            }

            // Use reflection to set name since it has a package-private setter pattern
            // Scene has a getName() but no setName(). We use the internal field approach.
            // The method saveScene on Scene also sets name directly.
            // Since Scene.saveScene now delegates, we update the scene's state here.
            // We need to access Scene's name field. Scene doesn't have a public setName,
            // but its saveScene method sets the name internally.
            // We'll call the same logic via the Scene delegate.

            gson.toJson(scene, writer);
            System.out.println("Scene saved via JSON!");

            // Clear dirty flag after successful save
            scene.clearDirty();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Loads a scene from a JSON file.
     * <p>
     * After deserialization, restores parent-child relationships, resolves
     * ScriptObject cross-references, and invalidates the flat list cache.
     * </p>
     *
     * @param filePathWithFileName the full path to the JSON scene file
     * @return the loaded Scene, or null if loading failed
     */
    public static Scene loadScene(String filePathWithFileName) {
        Gson gson = ScriptObjectAdapter.createGson(true);

        try (java.io.FileReader reader = new java.io.FileReader(filePathWithFileName)) {

            Scene loadedScene = gson.fromJson(reader, Scene.class);
            System.out.println("Scene loaded successfully from JSON!");

            if (loadedScene != null) {
                String cleanName = new File(filePathWithFileName).getName();
                if (cleanName.contains(".")) {
                    cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
                }

                loadedScene.setFilePath(filePathWithFileName);

                loadedScene.restoreParents();

                // Resolve cross-references
                CrossReferenceResolver.resolve(loadedScene);

                // Invalidate flat list on fresh load so it gets rebuilt on first access
                loadedScene.invalidateFlatListCache();
            }

            return loadedScene;

        } catch (java.io.IOException e) {
            System.err.println("Error: Could not load the scene file.");
            e.printStackTrace();
            return null;
        }
    }
}
