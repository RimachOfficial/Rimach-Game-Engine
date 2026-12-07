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
 *       kept on the client as a <b>remote proxy</b> (component is present but
 *       its Update/FixedUpdate/EarlyUpdate/LateUpdate methods are skipped).
 *       The client applies state from {@code COMPONENT_STATE} packets via
 *       {@link ScriptObject#readSyncData(PacketBuffer)}.</li>
 *   <li><b>false</b> → client-local: runs only on the client's local machine
 *       (e.g. visual effects, UI, input handling). Stripped from the server
 *       at load time.</li>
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
 *   <li><b>showDebug</b> — when true, server logs this entity's position + script state each tick</li>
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
     * (e.g. "userScripts.EnemyAI" in a game), value = true if server-authoritative.
     * <p>
     * Missing entries use the default: synced=true for all components
     * except those in {@code engine.net.*}.
     * Set a value to {@code false} to mark a component as client-local only.
     * </p>
     */
    public HashMap<String, Boolean> syncOverrides = new HashMap<>();

    /**
     * When true, the server logs this entity's position + script state
     * to the console every tick. Set in the scene JSON per-entity.
     */
    public boolean showDebug = false;

    // REMOTE PROXY TRACKING is handled purely by
    // {@link #shouldSkipOnClient(GameObject, ScriptObject)} which checks
    // {@link #isComponentSynced(ScriptObject)}. The old
    // {@code remoteProxyScripts} Set was dead code — it was never read
    // by {@code shouldSkipOnClient} and has been removed.
    //
    // {@link #markScriptsAsRemoteProxies(GameObject)} is retained as a
    // no-op for backward compatibility so existing callers don't break.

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
            return false; // Infrastructure — never skip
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
     * Returns true if the given script should be skipped during local execution
     * on the client (i.e., it's a remote proxy).
     * <p>
     * A script qualifies as a remote proxy if ALL of the following are true:
     * <ol>
     *   <li>This entity is NOT the local player ({@code isLocalPlayer == false})</li>
     *   <li>The script is marked as synced (server-authoritative)</li>
     *   <li>The script is NOT an {@code engine.net.*} infrastructure component</li>
     * </ol>
     * </p>
     *
     * @param go     the GameObject containing the script
     * @param script the script to check
     * @return true if the script should be skipped on the client
     */
    public static boolean shouldSkipOnClient(GameObject go, ScriptObject script) {
        if (go == null || script == null) return false;
        NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
        if (identity == null) return false;

        // === Server-side check ===
        // On the headless server, do NOT skip synced components — they are the
        // authoritative copies that should run. Only client-local (synced=false)
        // components should be skipped on the server (they were already stripped
        // by stripClientLocalComponents() during scene init, but guard anyway).
        if (engine.EngineContext.getServerNetwork() != null) {
            return !identity.isComponentSynced(script);
        }

        // Local player scripts always run on this client
        if (identity.isLocalPlayer) return false;
        // engine.net.* infrastructure is never skipped
        if (script.getClass().getName().startsWith("engine.net.")) return false;
        // UIColliderComponent must always execute on the client (registers collider each frame)
        if (script.getClass().getName().equals("components.UIColliderComponent")) return false;
        // If synced and not local player → remote proxy → skip execution
        return identity.isComponentSynced(script);
    }

    // ==========================================
    // COMPONENT STRIPPING (REPLACED)
    // ==========================================

    /**
     * Instead of removing server-authoritative components from the client,
     * marks them as remote proxies so their Update/FixedUpdate/EarlyUpdate/LateUpdate
     * are skipped but they remain on the client to receive COMPONENT_STATE packets.
     * <p>
     * Called on the <b>client</b> for remote entities to turn server-authoritative
     * components into remote proxies. NetworkIdentity and engine.net.* infrastructure
     * are always preserved and never proxied.
     * </p>
     *
     * @param go the GameObject whose synced components should become remote proxies
     */
    /**
     * Marks server-authoritative (synced) components as remote proxies on the
     * given GameObject.
     * <p>
     * This method is now a no-op because remote-proxy detection is handled
     * entirely by {@link #shouldSkipOnClient(GameObject, ScriptObject)} which
     * checks {@link #isComponentSynced(ScriptObject)} at runtime. The method
     * is retained for backward compatibility with existing callers.
     * </p>
     *
     * @param go the GameObject whose synced components should become remote proxies
     */
    public void markScriptsAsRemoteProxies(GameObject go) {
        // Remote proxy detection is now handled purely by shouldSkipOnClient().
        // The old remoteProxyScripts Set was dead code and has been removed.
        // This method is kept as a no-op for backward compatibility.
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
     * @deprecated Replaced by {@link #markScriptsAsRemoteProxies(GameObject)}.
     * This method now delegates to {@link #markScriptsAsRemoteProxies(GameObject)}
     * instead of removing components. Components are kept on the client but
     * their execution is skipped via {@link #shouldSkipOnClient(GameObject, ScriptObject)}.
     */
    @Deprecated
    public void stripServerSyncedComponents(GameObject go) {
        markScriptsAsRemoteProxies(go);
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