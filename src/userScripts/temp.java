package userScripts;

import engine.ScriptObject;
import engine.GameObject;
import java.awt.Graphics2D;

public class temp implements ScriptObject {

    // Public variables here will automatically appear in the engine's Inspector window!
    public float exampleSpeed = 5.0f;

    @Override
    public void Update(GameObject parent) {
        // TODO: Implement frame update logic. This runs ~60 times a second while playing.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // TODO: Implement custom rendering logic here. This runs after the standard drawing phase.
    }
}
