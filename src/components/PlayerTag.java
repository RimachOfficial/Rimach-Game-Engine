package components;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Marks the scene's player. Put it on the object the player controls when
 * that object is placed in the scene directly, instead of being created by a
 * {@link PlayerSpawner}. A spawner moves a tagged player to itself when play
 * starts (unless its {@code movePlacedPlayer} is off) and doesn't create a
 * second one. See {@link engine.PlayerSpawning}.
 */
public class PlayerTag implements ScriptObject {

    @Override
    public void Update(GameObject parent) {}
}
