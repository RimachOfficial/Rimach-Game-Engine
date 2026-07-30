package engine.net;

import java.awt.Color;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;

import engine.GameConfig;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;

/**
 * Factory that spawns remote-player {@link GameObject}s from network snapshot
 * entries on the client side.
 * <p>
 * This class encapsulates all client-local logic for building a representation
 * of a remote player: cloning unsynced components from the local player template,
 * assigning unique colors, and attaching the required network infrastructure
 * ({@link NetworkIdentity}, {@link NetworkTransform}).
 * </p>
 *
 * <p>
 * Separating this from {@link ClientNetworkManager} ensures that the network
 * manager only handles packet I/O, not entity construction — a clean separation
 * of concerns.
 * </p>
 */
public class RemotePlayerFactory {

    // ==========================================
    // DEFAULT COLOR PALETTE
    // ==========================================

    /** Default distinct colors for remote players. */
    private String[] remoteColors = {
        "#FF0000", // Red
        "#00FF00", // Green
        "#0000FF", // Blue
        "#FFFF00", // Yellow
        "#00FFFF", // Cyan
        "#FF00FF", // Magenta
        "#FF8800", // Orange
        "#8800FF", // Purple
        "#00FF88", // Spring green
        "#FF0088"  // Pink
    };

    /**
     * Replaces the default remote color palette. Call early, before any remote players join.
     * @param colors hex color strings (e.g. "#FF0000")
     */
    public void setRemoteColors(String[] colors) {
        if (colors != null && colors.length > 0) {
            this.remoteColors = colors;
        }
    }

    /**
     * Returns a hex color for a remote player based on their netId.
     * netId=assignedNetId is always the local player (magenta), netId>=2 get cycling colors.
     */
    public String colorForNetId(int netId) {
        int idx = (netId - 2) % remoteColors.length;
        if (idx < 0) idx = 0;
        return remoteColors[idx];
    }

    // ==========================================
    // SPAWN LOGIC
    // ==========================================

    /**
     * Spawns a new remote-player GameObject from a snapshot entry,
     * cloning client-local components from the local player template.
     *
     * @param se        the snapshot entry describing the remote player's state
     * @param scene     the active scene to add the new GameObject to
     * @param tick      the current server tick / timestamp for priming the interpolation buffer
     * @param localPlayerFinder a callback to find the local player GameObject
     */
    public void spawnRemotePlayer(PacketBuffer.SnapshotEntryData se, Scene scene, long tick,
                                   LocalPlayerFinder localPlayerFinder) {
        int spawnX = (se.x != 0f) ? Math.round(se.x) : GameConfig.DEFAULT_SPAWN_X;
        int spawnY = (se.y != 0f) ? Math.round(se.y) : GameConfig.DEFAULT_SPAWN_Y;

        System.out.println("[RemotePlayerFactory] Spawning remote player for netId: " + se.netId
            + " at (" + spawnX + ", " + spawnY + ")");

        GameObject remotePlayer = new GameObject(spawnX, spawnY, "RemotePlayer_" + se.netId);

        // Attach Network Identity
        NetworkIdentity identity = new NetworkIdentity();
        identity.netId = se.netId;
        identity.isLocalPlayer = false;
        remotePlayer.Add_Script(identity);

        // Attach Interpolation Transform
        NetworkTransform nt = new NetworkTransform();
        nt.pushSnapshot(tick, se.x, se.y);
        remotePlayer.Add_Script(nt);

        // Clone client-local components from the local player's template
        GameObject localPlayer = localPlayerFinder.findLocalPlayer();
        if (localPlayer != null) {
            cloneLocalComponents(localPlayer, remotePlayer, se.netId, identity);
        } else {
            System.err.println("[RemotePlayerFactory] WARNING: Could not find local player to clone components!"
                + " RemotePlayer_" + se.netId + " spawned without visual components.");
        }

        scene.Add_GameObjects(remotePlayer);
    }

    /**
     * Clones ALL components from the local player to the remote player, including
     * both client-local and server-authoritative (synced) components.
     * <p>
     * Synced components are kept on the remote player as <b>remote proxies</b>:
     * they remain present to receive COMPONENT_STATE packets from the server,
     * but their Update/FixedUpdate/EarlyUpdate/LateUpdate are skipped by the
     * engine loops (checked via {@link engine.net.NetworkIdentity#shouldSkipOnClient}).
     * </p>
     * <p>
     * engine.net.* infrastructure components (NetworkIdentity, NetworkTransform)
     * are already attached to the remote player above and are NOT cloned.
     * </p>
     */
    private void cloneLocalComponents(GameObject localPlayer, GameObject remotePlayer, int netId,
                                       NetworkIdentity remoteIdentity) {
        NetworkIdentity localIdentity = localPlayer.GetComponent(NetworkIdentity.class);
        if (localIdentity == null) return;

        int clonedCount = 0;
        int syncedCount = 0;
        for (ScriptObject script : localPlayer.getGameObjectScripts()) {
            String className = script.getClass().getName();

            // Skip engine.net.* — NetworkIdentity and NetworkTransform are
            // already attached to the remote player above
            if (className.startsWith("engine.net.")) {
                continue;
            }

            // Clone the component using its class
            try {
                ScriptObject cloned = (ScriptObject) script.getClass().getDeclaredConstructor().newInstance();
                // Copy public field values
                for (Field f : script.getClass().getFields()) {
                    if (Modifier.isTransient(f.getModifiers())) continue;
                    f.set(cloned, f.get(script));
                }

                // Skip CameraFollowComponent — remote players must NEVER steal the camera
                if (className.equals("components.CameraFollowComponent")) {
                    continue;
                }

                // Override the color on UIShapeComponent so each remote player gets a unique color
                if (className.equals("components.UIShapeComponent")) {
                    try {
                        Field colorField = cloned.getClass().getField("hexColor");
                        colorField.set(cloned, colorForNetId(netId));
                    } catch (Exception ignored) {
                        // hexColor field not present — silently skip
                    }
                }

                // Fix AnimationComponent: copy the transient clips HashMap manually
                if (className.equals("components.AnimationComponent")) {
                    try {
                        Field clipsField = cloned.getClass().getField("clips");
                        Field origClipsField = script.getClass().getField("clips");
                        clipsField.set(cloned, origClipsField.get(script));
                    } catch (Exception ignored) {
                        // clips field not present or not accessible — silently skip
                    }
                }

                // Ensure that components with maxHealth/currentHealth fields start
                // at maxHealth after cloning. The local template (scene JSON) may
                // set currentHealth to 0, so the remote clone should reset it.
                // Uses reflection on field names to avoid hardcoding class names.
                try {
                    Field maxHpField = cloned.getClass().getField("maxHealth");
                    Field curHpField = cloned.getClass().getField("currentHealth");
                    if (maxHpField.getType() == int.class && curHpField.getType() == int.class) {
                        curHpField.setInt(cloned, maxHpField.getInt(cloned));
                    }
                } catch (NoSuchFieldException | IllegalAccessException ignored) {
                    // fields not present on this component — silently skip
                }

                remotePlayer.Add_Script(cloned);
                clonedCount++;

                // If synced, mark as remote proxy
                if (localIdentity.isComponentSynced(script)) {
                    syncedCount++;
                }
            } catch (Exception e) {
                System.err.println("[RemotePlayerFactory] Failed to clone component " + className + ": " + e.getMessage());
            }
        }
        System.out.println("[RemotePlayerFactory] Cloned " + clonedCount + " component(s) for RemotePlayer_" + netId
            + " (" + syncedCount + " synced as remote proxies)");

        // Copy syncOverrides from local player and mark synced scripts as remote proxies
        remoteIdentity.syncOverrides = new HashMap<>(localIdentity.syncOverrides);
        remoteIdentity.markScriptsAsRemoteProxies(remotePlayer);
    }

    // ==========================================
    // FUNCTIONAL INTERFACE
    // ==========================================

    /**
     * Callback interface for finding the local player's {@link GameObject}.
     * Implemented by the caller to avoid coupling this factory to
     * {@link ClientNetworkManager} or any specific scene traversal logic.
     */
    @FunctionalInterface
    public interface LocalPlayerFinder {
        /** Returns the local player GameObject, or null if not yet available. */
        GameObject findLocalPlayer();
    }
}