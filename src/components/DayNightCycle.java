package components;

import engine.GameObject;
import engine.ScriptObject;
import engine.EngineContext;
import engine.LightSystem;
import java.awt.Graphics2D;

/**
 * Native component that creates a smooth day/night cycle by oscillating
 * {@link LightSystem#setAmbientLevel(float)} between 0.0 (pitch black)
 * and 1.0 (full daylight) using a sine wave.
 * <p>
 * Attach this to any GameObject in the scene. The cycle runs automatically
 * when the game is playing.
 * </p>
 *
 * <h3>Inspector Fields</h3>
 * <ul>
 *   <li>{@code speed} — how fast the cycle progresses (higher = faster day/night)</li>
 * </ul>
 */
public class DayNightCycle implements ScriptObject {

    /** Speed of the day/night cycle. Higher values cycle faster. */
    public float speed = 0.05f;

    /** Internal timer, accumulated each frame. */
    private transient float time = 0f;

    @Override
    public void Update(GameObject parent) {
        time += EngineContext.getDeltaSec() * speed;
        // Oscillate between 0.0 and 1.0 using sine
        float level = (float) (Math.sin(time) * 0.5 + 0.5);
        LightSystem.setAmbientLevel(level);
    }
}