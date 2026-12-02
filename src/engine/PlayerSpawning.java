package engine;

import engine.net.NetworkIdentity;
import engine.scene.HierarchyUtils;
import engine.scene.Prefab;
import java.util.ArrayList;
import java.util.List;

/**
 * Places the player when play starts, using the scene's {@link SpawnPoint}s (such as {@code components.PlayerSpawner}).
 * <h3>Which object is the player</h3>
 * The object whose {@link NetworkIdentity} has {@code isLocalPlayer} set, or
 * the object a spawner created.
 * <h3>Local play (editor Play, standalone game, network client)</h3>
 * <ul>
 *   <li>No spawner: the scene plays as placed.</li>
 *   <li>A spawner and no player: the player is created from the first
 *       spawner's prefab at the spawner's position.</li>
 *   <li>A spawner and a placed player: the player is moved to the spawner,
 *       unless the spawner's {@code movePlacedPlayer} is off.</li>
 * </ul>
 * <h3>Server</h3>
 * Joining players are placed at the spawners in turn; without spawners, where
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

    /** The first spawner's prefab path, or {@code null} when no spawner names one. */
    public static String findPlayerPrefab(Scene scene) {
        for (GameObject s : findSpawners(scene)) {
            String prefab = s.GetComponent(SpawnPoint.class).getPlayerPrefab();
            if (prefab != null && !prefab.isBlank()) return prefab;
        }
        return null;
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
        GameObject player = findLocalPlayer(scene);
        if (spawners.isEmpty()) return player;

        GameObject spawnObj = spawners.get(0);
        SpawnPoint spawner = spawnObj.GetComponent(SpawnPoint.class);
        int x = spawnObj.getGameObject_XPos();
        int y = spawnObj.getGameObject_YPos();

        if (player == null) {
            String prefab = findPlayerPrefab(scene);
            player = prefab != null ? Prefab.instantiate(prefab) : null;
            if (player == null) return null;
            moveTo(player, x, y);
            scene.Add_GameObjects(player);
            spawner.setSpawnedPlayer(player);
            EngineLog.info("[Spawn] Created the player from " + prefab + " at (" + x + ", " + y + ")");
        } else if (spawner.isMovePlacedPlayer()) {
            moveTo(player, x, y);
        }
        return player;
    }

    /** Moves an object and its children so the object sits at (x, y). */
    public static void moveTo(GameObject obj, int x, int y) {
        HierarchyUtils.offsetAllObjects(obj, x - obj.getGameObject_XPos(), y - obj.getGameObject_YPos());
    }
}
