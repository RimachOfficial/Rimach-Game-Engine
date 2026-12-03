package engine;

import engine.net.NetworkIdentity;
import engine.scene.HierarchyUtils;
import engine.scene.Prefab;
import java.util.ArrayList;
import java.util.List;

/**
 * Places the player when play starts, using the scene's {@link SpawnPoint}s (such as {@code components.PlayerSpawner}).
 * <h3>The player definition</h3>
 * A spawner's player definition is its prefab ({@link SpawnPoint#getPlayerPrefab()})
 * when one is set and loads, and otherwise its first child: an ordinary
 * GameObject with the player's scripts, edited in the inspector and saved
 * with the scene. When play starts the child is taken out of the scene (so
 * it is never updated or drawn) and the definition is kept on the spawner;
 * the player is a copy of it. The copy keeps the definition's name.
 * <h3>Which object is the player</h3>
 * The object whose {@link NetworkIdentity} has {@code isLocalPlayer} set, or
 * the object a spawner created.
 * <h3>Local play (editor Play, standalone game, network client)</h3>
 * <ul>
 *   <li>No spawner: the scene plays as placed.</li>
 *   <li>A spawner and no player: a copy of the first spawner's definition
 *       becomes the player, at that spawner.</li>
 *   <li>A spawner and a placed player: the player is moved to the spawner,
 *       unless the spawner's {@code movePlacedPlayer} is off.</li>
 * </ul>
 * <h3>Server</h3>
 * Joining players are copies of the first spawner's definition (or of the
 * placed player), placed at the spawners in turn; without spawners, where
 * the scene's player was placed; without either, at
 * {@link GameConfig#DEFAULT_SPAWN_X}/{@link GameConfig#DEFAULT_SPAWN_Y}.
 * See {@link engine.net.ServerNetworkManager#getSpawnPoint(int)}.
 */
public final class PlayerSpawning {

    private PlayerSpawning() {}

    /** The scene's active objects that have a {@link SpawnPoint}, in scene order. */
    public static List<GameObject> findSpawners(Scene scene) {
        List<GameObject> out = new ArrayList<>();
        if (scene == null) return out;
        for (GameObject obj : scene.getAllGameObjectsFlat()) {
            if (obj.isActive() && obj.GetComponent(SpawnPoint.class) != null) out.add(obj);
        }
        return out;
    }

    /** The positions of the scene's spawners, in scene order, as {x, y}. */
    public static List<float[]> findSpawnPoints(Scene scene) {
        List<float[]> out = new ArrayList<>();
        for (GameObject s : findSpawners(scene)) {
            out.add(new float[] {s.getGameObject_XPos(), s.getGameObject_YPos()});
        }
        return out;
    }

    /**
     * A spawner's player definition: the one kept at play start, or else its
     * prefab (when set and loadable), or else the spawner object's first child.
     *
     * @param spawnerObj an object with a {@link SpawnPoint}
     * @return the definition, or {@code null} when the spawner has none
     */
    public static GameObject findPlayerDefinition(GameObject spawnerObj) {
        if (spawnerObj == null) return null;
        SpawnPoint spawner = spawnerObj.GetComponent(SpawnPoint.class);
        if (spawner == null) return null;
        if (spawner.getPlayerDefinition() != null) return spawner.getPlayerDefinition();
        GameObject prefab = loadPrefab(spawner);
        if (prefab != null) return prefab;
        return spawnerObj.getChildren().isEmpty() ? null : spawnerObj.getChildren().get(0);
    }

    /** The first spawner's player definition in the scene, or {@code null}. */
    public static GameObject findPlayerDefinition(Scene scene) {
        for (GameObject s : findSpawners(scene)) {
            GameObject def = findPlayerDefinition(s);
            if (def != null) return def;
        }
        return null;
    }

    /**
     * Fixes each spawner's definition for play: takes its child out of the
     * scene (so it is never updated or drawn and doesn't count as a placed
     * player) and keeps the definition, the prefab or else that child, on the
     * spawner. Safe to call more than once.
     *
     * @param scene the scene about to be played
     */
    public static void takePlayerDefinitions(Scene scene) {
        for (GameObject spawnerObj : findSpawners(scene)) {
            SpawnPoint spawner = spawnerObj.GetComponent(SpawnPoint.class);
            if (spawner.getPlayerDefinition() != null) continue;
            GameObject child = spawnerObj.getChildren().isEmpty() ? null : spawnerObj.getChildren().get(0);
            if (child != null) {
                scene.remove_GameObject(child);
                removeFollow(child);
            }
            GameObject prefab = loadPrefab(spawner);
            spawner.setPlayerDefinition(prefab != null ? prefab : child);
        }
    }

    /**
     * Makes a new player from a spawner's definition, active and standing at
     * the spawner. It is not added to any scene.
     *
     * @param spawnerObj an object with a {@link SpawnPoint}
     * @return the new player, or {@code null} when the spawner has no definition
     */
    public static GameObject createPlayer(GameObject spawnerObj) {
        GameObject def = findPlayerDefinition(spawnerObj);
        if (def == null) return null;
        GameObject player = HierarchyUtils.deepCopy(def);
        removeFollow(player);
        player.setActive(true);
        moveTo(player, spawnerObj.getGameObject_XPos(), spawnerObj.getGameObject_YPos());
        return player;
    }

    /**
     * The scene's player: the object marked as the local player, or one a
     * spawner created. {@code null} when there is none.
     */
    public static GameObject findLocalPlayer(Scene scene) {
        if (scene == null) return null;
        List<GameObject> all = scene.getAllGameObjectsFlat();
        for (GameObject obj : all) {
            NetworkIdentity id = obj.GetComponent(NetworkIdentity.class);
            if (id != null && id.isLocalPlayer) return obj;
        }
        for (GameObject s : findSpawners(scene)) {
            GameObject spawned = s.GetComponent(SpawnPoint.class).getSpawnedPlayer();
            if (spawned != null && all.contains(spawned)) return spawned;
        }
        return null;
    }

    /**
     * Places the player for local play, as described above. Safe to call more
     * than once: a player that exists is never created again.
     *
     * @param scene the scene about to be played
     * @return the player, or {@code null} if the scene has none and can't create one
     */
    public static GameObject prepareLocalPlay(Scene scene) {
        List<GameObject> spawners = findSpawners(scene);
        if (spawners.isEmpty()) return findLocalPlayer(scene);

        takePlayerDefinitions(scene);
        GameObject player = findLocalPlayer(scene);
        if (player != null) {
            GameObject spawnObj = spawners.get(0);
            if (spawnObj.GetComponent(SpawnPoint.class).isMovePlacedPlayer()) {
                moveTo(player, spawnObj.getGameObject_XPos(), spawnObj.getGameObject_YPos());
            }
            return player;
        }

        for (GameObject spawnObj : spawners) {
            player = createPlayer(spawnObj);
            if (player == null) continue;
            scene.Add_GameObjects(player);
            spawnObj.GetComponent(SpawnPoint.class).setSpawnedPlayer(player);
            EngineLog.info("[Spawn] Created " + player.Get_GameObjectName() + " at ("
                + player.getGameObject_XPos() + ", " + player.getGameObject_YPos() + ")");
            return player;
        }
        EngineLog.info("[Spawn] No player placed and no spawner has a player definition (a prefab or a child object)");
        return null;
    }

    /** Moves an object and its children so the object sits at (x, y). */
    public static void moveTo(GameObject obj, int x, int y) {
        HierarchyUtils.offsetAllObjects(obj, x - obj.getGameObject_XPos(), y - obj.getGameObject_YPos());
    }

    /** The spawner's prefab as a new object, or {@code null} when none is set or it can't be read. */
    private static GameObject loadPrefab(SpawnPoint spawner) {
        String path = spawner.getPlayerPrefab();
        if (path == null || path.isBlank()) return null;
        GameObject prefab = Prefab.instantiate(path);
        if (prefab == null) EngineLog.info("[Spawn] Could not load the prefab " + path + "; using the spawner's child");
        return prefab;
    }

    /** A root object shouldn't keep following the spawner it was defined under. */
    private static void removeFollow(GameObject obj) {
        ScriptObject follow = obj.GetComponent(components.FollowParentTransform.class);
        if (follow != null) obj.Remove_Script(follow);
    }
}
