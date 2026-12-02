package components;

import engine.EditorHooks;
import engine.GameObject;
import engine.SpawnPoint;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Marks where players appear. Put it on an empty GameObject.
 * <p>
 * When play starts, the player is placed at the first spawner: if the scene
 * has no player yet, one is created from {@link #playerPrefab}; if a player is
 * already placed, it is moved here (unless {@link #movePlacedPlayer} is off).
 * On a server, each joining player gets the next spawner in turn. See
 * {@link engine.PlayerSpawning} for the full rules and fallbacks.
 * </p>
 */
public class PlayerSpawner implements SpawnPoint {

    /** Prefab to create the player from when the scene has none (path or file name in assets/prefabs). */
    public String playerPrefab = "";

    /** Move a player that is already placed in the scene to this spawner. */
    public boolean movePlacedPlayer = true;

    /** The player this spawner created, so play doesn't create a second one. */
    public transient GameObject spawnedPlayer;

    private static final Color GIZMO = new Color(80, 220, 120);

    @Override
    public void Update(GameObject parent) {}

    @Override public String getPlayerPrefab() { return playerPrefab; }
    @Override public boolean isMovePlacedPlayer() { return movePlacedPlayer; }
    @Override public GameObject getSpawnedPlayer() { return spawnedPlayer; }
    @Override public void setSpawnedPlayer(GameObject player) { spawnedPlayer = player; }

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
        g2.drawString("Spawn", x - 16, y - 18);
    }
}
