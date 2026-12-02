package engine;

/**
 * A script that marks where players appear (see {@link PlayerSpawning}).
 * The engine works with this interface, so any component can act as a
 * spawn point; the built-in one is {@code components.PlayerSpawner}.
 */
public interface SpawnPoint extends ScriptObject {

    /** Prefab to create the player from when the scene has none (blank for none). */
    String getPlayerPrefab();

    /** True to move a player already placed in the scene to this spawn point. */
    boolean isMovePlacedPlayer();

    /** The player this spawn point created, or {@code null}. */
    GameObject getSpawnedPlayer();

    /** Remembers the player this spawn point created. */
    void setSpawnedPlayer(GameObject player);
}
