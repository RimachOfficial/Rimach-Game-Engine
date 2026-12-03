package components;

import engine.EditorHooks;
import engine.GameObject;
import engine.SpawnPoint;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Marks where players appear. Put it on an empty GameObject. The player's
 * definition is either a prefab ({@link #playerPrefab}, picked with
 * Browse... in the inspector) or, when that is blank, the spawner's first
 * child object. To use a child, right-click the player in the hierarchy and
 * choose "Make Player Spawner".
 * <p>
 * When play starts, the child is taken out of the scene. If the scene
 * has no player, a copy of the definition becomes the player at this
 * spawner; if a player is already placed, it is moved here (unless
 * {@link #movePlacedPlayer} is off). On a server, each joining player is a
 * copy of the definition at the next spawner in turn. See
 * {@link engine.PlayerSpawning} for the full rules and fallbacks.
 * </p>
 */
public class PlayerSpawner implements SpawnPoint {

    /** Prefab to create the player from (path, or file name in assets/prefabs). Blank uses the first child. */
    public String playerPrefab = "";

    /** Move a player that is already placed in the scene to this spawner. */
    public boolean movePlacedPlayer = true;

    /** The player this spawner created, so play doesn't create a second one. */
    public transient GameObject spawnedPlayer;

    /** The player definition, once play start has taken it out of the scene. */
    public transient GameObject playerDefinition;

    private static final Color GIZMO = new Color(80, 220, 120);

    @Override
    public void Update(GameObject parent) {}

    @Override public String getPlayerPrefab() { return playerPrefab; }
    @Override public boolean isMovePlacedPlayer() { return movePlacedPlayer; }
    @Override public GameObject getSpawnedPlayer() { return spawnedPlayer; }
    @Override public void setSpawnedPlayer(GameObject player) { spawnedPlayer = player; }
    @Override public GameObject getPlayerDefinition() { return playerDefinition; }
    @Override public void setPlayerDefinition(GameObject definition) { playerDefinition = definition; }

    /** Draws a marker in the editor's scene view only. */
    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!EditorHooks.isSceneEditorVisible()) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(GIZMO);
        g2.setStroke(new BasicStroke(2f));
        g2.drawOval(x - 14, y - 14, 28, 28);
        g2.drawLine(x - 20, y, x + 20, y);
        g2.drawLine(x, y - 20, x, y + 20);
        boolean hasPlayer = !parent.getChildren().isEmpty() || (playerPrefab != null && !playerPrefab.isBlank());
        g2.drawString(hasPlayer ? "Spawn" : "Spawn (no player)", x - 16, y - 18);
    }
}
