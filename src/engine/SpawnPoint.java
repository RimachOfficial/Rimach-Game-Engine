package engine;

/**
 * A script that marks where players appear (see {@link PlayerSpawning}).
 * The engine works with this interface, so any component can act as a
 * spawn point; the built-in one is {@code components.PlayerSpawner}.
 * <p>
 * The player's definition is the prefab named by {@link #getPlayerPrefab()}
 * when one is set, and otherwise the spawn point object's first child: an
 * ordinary GameObject with the player's scripts, edited in the inspector and
 * saved with the scene. When play starts, the engine takes the child out of
 * the scene and keeps the definition here, so copies of it can be spawned.
 * </p>
 */
public interface SpawnPoint extends ScriptObject {

    /** Prefab to create the player from (blank to use the first child instead). */
    String getPlayerPrefab();

    /** True to move a player already placed in the scene to this spawn point. */
    boolean isMovePlacedPlayer();

    /** The player this spawn point created, or {@code null}. */
    GameObject getSpawnedPlayer();

    /** Remembers the player this spawn point created. */
    void setSpawnedPlayer(GameObject player);

    /** The player definition taken out of the scene at play start, or {@code null}. */
    GameObject getPlayerDefinition();

    /** Keeps the player definition taken out of the scene at play start. */
    void setPlayerDefinition(GameObject definition);
}
