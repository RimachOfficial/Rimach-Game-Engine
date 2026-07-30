package userScripts;

import engine.GameObject;
import engine.ScriptObject;
import engine.EngineContext;
import engine.LightSystem;

/**
 * User script that creates a smooth day/night cycle by oscillating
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
public class DayNightCycle implements ScriptObject, engine.ITimeProvider {

    /** Speed of the day/night cycle. Higher values cycle faster. */
    public float speed = 0.05f;

    /** Internal timer, accumulated each frame. */
    private transient float time = 0f;

    /** Returns the current time accumulator (for server broadcast). */
    public float getTime() {
        return time;
    }

    /**
     * Sets the time accumulator directly (called by server when ticking).
     * This allows the server to drive the day-night cycle.
     */
    public void setTime(float t) {
        this.time = t;
    }

    @Override
    public void Update(GameObject parent) {
        // If we're a networked client receiving GLOBAL_STATE from the server,
        // the server drives the time. Check via EngineContext.
        // Resolve client network through EngineContext (no direct class reference to ClientNetworkManager)
        engine.net.ClientNetworkManager client = EngineContext.getClientNetwork();
        if (client != null && client.isConnected() && client.hasServerDayNightTime()) {
            time = client.getServerDayNightTime();
        } else {
            time += EngineContext.getDeltaSec() * speed;
        }

        // Oscillate between 0.0 and 1.0 using sine
        float level = (float) (Math.sin(time) * 0.5 + 0.5);
        LightSystem.setAmbientLevel(level);
    }
}