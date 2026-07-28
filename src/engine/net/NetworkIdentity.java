package engine.net;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;
import java.util.HashMap;

/**
 * ScriptObject that assigns a network identity to a GameObject.
 * <p>
 * Every networked entity in the scene must have a NetworkIdentity component.
 * The {@link #netId} is assigned by the server on connection and used to
 * match world-snapshot entries to local GameObjects.
 * </p>
 *
 * <h3>Per-Component Sync Control</h3>
 * <p>
 * The {@link #syncOverrides} map controls which components on this GameObject
 * are server-authoritative ("synced"). For each component (keyed by fully-
 * qualified class name):
 * </p>
 * <ul>
 *   <li><b>true</b> (or missing) → server-authoritative: runs on the server,
 *       stripped from remote clients. The client only receives position updates.</li>
 *   <li><b>false</b> → client-local: stripped from the server at load time,
 *       runs only on the client's local machine (e.g. visual effects, UI).</li>
 * </ul>
 * <p>
 * Components in the {@code engine.net.*} package are always kept on both sides
 * (network infrastructure). All other components default to synced=true.
 * </p>
 *
 * <h3>Inspector fields</h3>
 * <ul>
 *   <li><b>netId</b> — unique network identifier (set at runtime, 0 = unassigned)</li>
 *   <li><b>isLocalPlayer</b> — true only for the local client's own entity</li>
 *   <li><b>syncOverrides</b> — per-component sync flags (key=className, value=synced)</li>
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

    /**
     * Per-component sync overrides. Key = fully-qualified class name
     * (e.g. "userScripts.EnemyAI"), value = true if server-authoritative.
     * <p>
     * Missing entries use the default: synced=true for all components
     * except those in {@code engine.net.*}.
     * Set a value to {@code false} to mark a component as client-local only.
     * </p>
     */
    public HashMap<String, Boolean> syncOverrides = new HashMap<>();

    // ==========================================
    // SYNC QUERY
    // ==========================================

    /**
     * Returns whether the given component class should be server-authoritative
     * (synced). Checks {@link #syncOverrides} first; if no override exists,
     * returns true for everything except {@code engine.net.*} components.
     *
     * @param script the script object instance to check
     * @return true if the component should run on the server / be stripped from clients
     */
    public boolean isComponentSynced(ScriptObject script) {
        String className = script.getClass().getName();
        // engine.net.* components are always kept on both sides (infrastructure)
        if (className.startsWith("engine.net.")) {
            return true;
        }
        // Check explicit overrides
        Boolean override = syncOverrides.get(className);
        if (override != null) {
            return override;
        }
        // Default: synced
        return true;
    }

    /**
     * Strips unsynced (client-local) components from the given GameObject,
     * keeping only server-authoritative components.
     * <p>
     * Called on the <b>server</b> after scene load / player spawn to ensure only
     * server-authoritative scripts run in the headless tick.
     * Components marked as synced=false (client-local) are removed.
     * NetworkIdentity and engine.net.* infrastructure are always preserved.
     * </p>
     *
     * @param go the GameObject to strip
     */
    public void stripClientLocalComponents(GameObject go) {
        java.util.List<ScriptObject> scripts = go.getGameObjectScripts();
        java.util.ArrayList<ScriptObject> toRemove = new java.util.ArrayList<>();
        for (ScriptObject s : scripts) {
            if (s == this) continue;
            if (s.getClass().getName().startsWith("engine.net.")) continue;
            if (!isComponentSynced(s)) {
                toRemove.add(s);
            }
        }
        for (ScriptObject s : toRemove) {
            go.Remove_Script(s);
        }
    }

    /**
     * Strips server-authoritative (synced) components from the given GameObject,
     * keeping only client-local components.
     * <p>
     * Called on the <b>client</b> for remote entities to remove server-authoritative
     * components that should not run locally (their state is driven by snapshots).
     * NetworkIdentity and engine.net.* infrastructure are always preserved.
     * </p>
     *
     * @param go the GameObject to strip
     */
    public void stripServerSyncedComponents(GameObject go) {
        java.util.List<ScriptObject> scripts = go.getGameObjectScripts();
        java.util.ArrayList<ScriptObject> toRemove = new java.util.ArrayList<>();
        for (ScriptObject s : scripts) {
            if (s == this) continue;
            if (s.getClass().getName().startsWith("engine.net.")) continue;
            if (isComponentSynced(s)) {
                toRemove.add(s);
            }
        }
        for (ScriptObject s : toRemove) {
            go.Remove_Script(s);
        }
    }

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