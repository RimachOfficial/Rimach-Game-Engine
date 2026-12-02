package engine.scene;

import engine.EngineSettings;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObjectAdapter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * A GameObject saved to its own file (with its scripts, field values and
 * children) so copies of it can be created at runtime, for example a player
 * that a {@code PlayerSpawner} creates in a scene where none is placed.
 * <p>
 * Prefabs use the same JSON as scene files. They live in
 * {@link EngineSettings#prefabsDir} by convention, with the extension
 * {@value #EXTENSION}.
 * </p>
 */
public final class Prefab {

    /** File extension for prefabs. */
    public static final String EXTENSION = ".prefab.json";

    private Prefab() {}

    /**
     * Saves an object (and its children) as a prefab.
     *
     * @param obj  the object to save
     * @param file where to write it
     * @throws IOException if the file can't be written
     */
    public static void save(GameObject obj, File file) throws IOException {
        File dir = file.getAbsoluteFile().getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Could not create " + dir);
        }
        String json = ScriptObjectAdapter.createGson().toJson(obj, GameObject.class);
        Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Creates a new object from a prefab file. The object is not added to any scene.
     *
     * @param path the prefab's path, or its file name inside {@link EngineSettings#prefabsDir}
     * @return a fresh object with its children linked, or {@code null} if the file can't be read
     */
    public static GameObject instantiate(String path) {
        File file = resolve(path);
        if (file == null) return null;
        try {
            String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            GameObject obj = ScriptObjectAdapter.createGson().fromJson(json, GameObject.class);
            if (obj != null) linkChildren(obj);
            return obj;
        } catch (IOException | RuntimeException e) {
            engine.EngineLog.info("Prefab: could not load " + path + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Finds a prefab file: the path as given, or the file name inside
     * {@link EngineSettings#prefabsDir} (as in an exported game).
     *
     * @param path the stored path
     * @return the existing file, or {@code null}
     */
    public static File resolve(String path) {
        if (path == null || path.isBlank()) return null;
        File direct = new File(path);
        if (direct.isFile()) return direct;
        File inDir = new File(EngineSettings.prefabsDir, direct.getName());
        return inDir.isFile() ? inDir : null;
    }

    private static void linkChildren(GameObject parent) {
        for (GameObject child : parent.getChildren()) {
            child.setParent(parent);
            Scene.attachFollowParentTransform(child);
            linkChildren(child);
        }
    }
}
