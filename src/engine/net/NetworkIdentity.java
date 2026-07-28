package engine.net;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;

/**
 * ScriptObject that assigns a network identity to a GameObject.
 * <p>
 * Every networked entity in the scene must have a NetworkIdentity component.
 * The {@link #netId} is assigned by the server on connection and used to
 * match world-snapshot entries to local GameObjects.
 * </p>
 *
 * <h3>Inspector fields</h3>
 * <ul>
 *   <li><b>netId</b> — unique network identifier (set at runtime, 0 = unassigned)</li>
 *   <li><b>isLocalPlayer</b> — true only for the local client's own entity</li>
 * </ul>
 */
public class NetworkIdentity implements ScriptObject {

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Unique network ID assigned by the server. 0 means unregistered. */
    public int netId = 0;

    /** True if this is the local player's own entity (receives input). */
    public boolean isLocalPlayer = false;

    // ==========================================
    // SCRIPT OBJECT LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic — identity is purely data
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No rendering needed
    }
}