package engine.net;

import engine.GameObject;
import engine.ScriptObject;
import engine.EngineContext;
import engine.Scene;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Native component that marks a GameObject for network synchronization.
 * <p>
 * Attach this to any GameObject that should be synced between server and clients.
 * The server reads these components to build {@link NetPacket.WorldSnapshot} packets.
 * Clients use them to apply incoming entity states to local GameObjects.
 * </p>
 *
 * <p>Inspector fields:</p>
 * <ul>
 *   <li>{@code networkId} — unique ID assigned by the server (-1 = local only)</li>
 *   <li>{@code ownerClientId} — the client that controls this entity (-1 = AI/world)</li>
 *   <li>{@code prefabName} — name used when spawning on clients</li>
 * </ul>
 */
public class NetEntityComponent implements ScriptObject {

    /** Unique network ID assigned by the server. -1 means local-only (not synced). */
    public int networkId = -1;

    /** The client ID that owns/controls this entity. -1 = AI or world object (server controls). */
    public int ownerClientId = -1;

    /**
     * Prefab name used when the server sends a SpawnObject packet.
     * Clients use this to instantiate the correct GameObject template.
     */
    public String prefabName = "";

    /**
     * Returns all GameObjects in the active scene that have a NetEntityComponent.
     * Used by the server to build world snapshots.
     */
    public static List<GameObject> getAllNetworkedObjects() {
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return new ArrayList<>();

        List<GameObject> result = new ArrayList<>();
        for (GameObject obj : scene.getCachedFlatList()) {
            if (!obj.isActive()) continue;
            NetEntityComponent net = obj.GetComponent(NetEntityComponent.class);
            if (net != null && net.networkId >= 0) {
                result.add(obj);
            }
        }
        return result;
    }

    /**
     * Finds a networked GameObject by its networkId.
     * Returns null if not found.
     */
    public static GameObject findByNetworkId(int networkId) {
        Scene scene = EngineContext.getActiveScene();
        if (scene == null) return null;

        for (GameObject obj : scene.getCachedFlatList()) {
            NetEntityComponent net = obj.GetComponent(NetEntityComponent.class);
            if (net != null && net.networkId == networkId) {
                return obj;
            }
        }
        return null;
    }

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void Update(GameObject parent) {
        // Network entities don't need per-frame logic — they're updated
        // by the NetEntitySystem (snapshot application on client side).
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Optionally render network debug info
        // (can be extended later)
    }

    /**
     * Builds an {@link NetPacket.EntityState} from this component and its parent.
     */
    public NetPacket.EntityState toEntityState(GameObject parent) {
        NetPacket.EntityState state = new NetPacket.EntityState();
        state.networkId = this.networkId;
        state.x = parent.getGameObject_XPos();
        state.y = parent.getGameObject_YPos();
        state.active = parent.isActive();
        state.hp = 100f; // Default — game scripts override via SendMessage
        state.animState = 0;
        state.customData = "";
        return state;
    }

    /**
     * Applies an {@link NetPacket.EntityState} to the parent GameObject.
     */
    public void applyEntityState(GameObject parent, NetPacket.EntityState state) {
        if (parent == null || state == null) return;
        parent.setGameObject_XPos(Math.round(state.x));
        parent.setGameObject_YPos(Math.round(state.y));
        parent.setActive(state.active);

        // Sync collision system if active
        if (EngineContext.getCollisionSystem() != null) {
            EngineContext.getCollisionSystem().syncColliderPosition(parent);
        }
    }

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 0; }
}