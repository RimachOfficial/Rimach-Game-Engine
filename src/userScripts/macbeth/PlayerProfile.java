package userScripts.macbeth;

import engine.GameObject;
import engine.ScriptObject;

/**
 * Who is playing. MacbethGame saves the name with
 * {@code GameSave.save("name", player)} and brings it back next time with
 * {@code GameSave.load(player)}.
 */
public class PlayerProfile implements ScriptObject {

    /** The name the player typed and confirmed. */
    public String name = "";

    @Override
    public void Update(GameObject parent) {}
}
