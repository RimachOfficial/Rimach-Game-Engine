package engine.commands;

import components.FollowParentTransform;
import components.PlayerSpawner;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;

/**
 * Turns a player object into a spawner's player definition: adds a
 * "PlayerSpawner" object where the player stands and moves the player under
 * it as its first child. From then on, play spawns a copy of the player at
 * the spawner (see {@link engine.PlayerSpawning}). Undo puts the player back.
 */
public class MakePlayerSpawnerCommand implements Command {

    private final Scene scene;
    private final GameObject player;
    private final GameObject originalParent;
    private final boolean hadFollow;
    private final GameObject spawner;

    /**
     * @param scene  the scene the player is in
     * @param player the object to turn into the spawner's player definition
     */
    public MakePlayerSpawnerCommand(Scene scene, GameObject player) {
        this.scene = scene;
        this.player = player;
        this.originalParent = player.getParent();
        this.hadFollow = player.GetComponent(FollowParentTransform.class) != null;
        this.spawner = new GameObject(player.getGameObject_XPos(), player.getGameObject_YPos(), "PlayerSpawner");
        this.spawner.Add_Script(new PlayerSpawner());
    }

    /** The spawner this command adds. */
    public GameObject getSpawner() {
        return spawner;
    }

    @Override
    public void execute() {
        scene.Add_GameObjects(spawner, originalParent);
        scene.remove_GameObject(player);
        scene.Add_GameObjects(player, spawner);
        scene.setSelectedObject(spawner);
    }

    @Override
    public void undo() {
        scene.remove_GameObject(player);
        if (!hadFollow) {
            ScriptObject follow = player.GetComponent(FollowParentTransform.class);
            if (follow != null) player.Remove_Script(follow);
        }
        scene.remove_GameObject(spawner);
        scene.Add_GameObjects(player, originalParent);
        scene.setSelectedObject(player);
    }

    @Override
    public String getDescription() {
        return "Make Player Spawner for '" + player.Get_GameObjectName() + "'";
    }
}
