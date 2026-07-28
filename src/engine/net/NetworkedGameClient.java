package engine.net;

import engine.GameObject;
import engine.Scene;
import engine.net.NetPacket.*;

import java.util.HashMap;

/**
 * Client-side network handler that manages connection to a dedicated server.
 * <p>
 * Callers (e.g. a modified {@code StandalonePlayer}) create one instance per game session.
 * </p>
 */
public class NetworkedGameClient {

    private int clientId = -1;
    private int playerNetworkId = -1;
    private final HashMap<Integer, GameObject> entityMap = new HashMap<>();
    private final Scene localScene;
    private final String host;
    private final int port;
    private final String playerName;
    private final String prefabName;
    private boolean inGame = false;
    private Input lastSentInput;

    public NetworkedGameClient(String host, int port, String playerName,
                                String prefabName, Scene localScene) {
        this.host = host;
        this.port = port;
        this.playerName = playerName;
        this.prefabName = prefabName;
        this.localScene = localScene;
    }

    public boolean connect() {
        NetworkManager net = NetworkManager.getInstance();

        final boolean[] joined = {false};

        // Listen for JoinAccept — filter by our clientId once assigned
        net.onJoinAccept(accept -> {
            this.clientId = accept.clientId;
            this.playerNetworkId = accept.playerNetworkId;
            joined[0] = true;
            System.out.println("[NetClient] Joined as client " + clientId);
        });

        net.onWorldSnapshot(this::applySnapshot);
        net.onSpawnObject(this::spawnLocalEntity);
        net.onDespawnObject(this::despawnLocalEntity);
        net.onGameEvent(event ->
            System.out.println("[NetClient] Event: " + event.eventType));

        // Connect
        try {
            net.connect(host, port);
        } catch (Exception e) {
            System.err.println("[NetClient] Connection failed: " + e.getMessage());
            return false;
        }

        // Send JoinRequest
        JoinRequest req = new JoinRequest();
        req.playerName = playerName;
        req.prefabName = prefabName;
        net.send(req);

        // Wait for JoinAccept with timeout
        long timeout = System.currentTimeMillis() + 5000;
        while (!joined[0] && System.currentTimeMillis() < timeout) {
            try { Thread.sleep(10); } catch (InterruptedException e) { break; }
        }

        if (!joined[0]) {
            System.err.println("[NetClient] Timed out waiting for JoinAccept.");
            disconnect();
            return false;
        }

        inGame = true;
        return true;
    }

    public void tick() {
        // No explicit polling needed — NetworkManager dispatches on reader threads
    }

    public void sendInput(boolean[] keysDown, boolean[] mouseDown, float mouseX, float mouseY) {
        if (!inGame || clientId < 0) return;

        Input input = new Input();
        input.clientId = clientId;
        input.tick = System.currentTimeMillis();
        input.keysDown = keysDown;
        input.mouseDown = mouseDown;
        input.mouseX = mouseX;
        input.mouseY = mouseY;

        // Deduplicate
        if (lastSentInput != null
            && arraysEqual(lastSentInput.keysDown, input.keysDown)
            && arraysEqual(lastSentInput.mouseDown, input.mouseDown)
            && lastSentInput.mouseX == input.mouseX
            && lastSentInput.mouseY == input.mouseY) {
            return;
        }

        NetworkManager.getInstance().send(input);
        lastSentInput = input;
    }

    public void sendGameEvent(String eventType, String payload) {
        if (!inGame) return;
        GameEvent event = new GameEvent();
        event.eventType = eventType;
        event.senderId = clientId;
        event.payload = payload;
        NetworkManager.getInstance().send(event);
    }

    public void disconnect() {
        inGame = false;
        NetworkManager.getInstance().stop();
        entityMap.clear();
        System.out.println("[NetClient] Disconnected.");
    }

    private void applySnapshot(WorldSnapshot snapshot) {
        if (snapshot.entities == null) return;
        for (EntityState state : snapshot.entities) {
            GameObject obj = entityMap.get(state.networkId);
            if (obj == null) continue;
            NetEntityComponent nc = obj.GetComponent(NetEntityComponent.class);
            if (nc != null) nc.applyEntityState(obj, state);
        }
    }

    private void spawnLocalEntity(SpawnObject spawn) {
        if (localScene == null || entityMap.containsKey(spawn.networkId)) return;

        GameObject obj = new GameObject(
            Math.round(spawn.x), Math.round(spawn.y),
            spawn.prefabName + "_" + spawn.networkId);

        NetEntityComponent nc = new NetEntityComponent();
        nc.networkId = spawn.networkId;
        nc.ownerClientId = spawn.ownerClientId;
        nc.prefabName = spawn.prefabName;
        obj.Add_Script(nc);
        localScene.Add_GameObjects(obj);
        entityMap.put(spawn.networkId, obj);

        System.out.println("[NetClient] Spawned " + spawn.prefabName
            + " (netId=" + spawn.networkId + ")");
    }

    private void despawnLocalEntity(DespawnObject despawn) {
        GameObject obj = entityMap.remove(despawn.networkId);
        if (obj != null && localScene != null) {
            localScene.remove_GameObject(obj);
        }
    }

    private static boolean arraysEqual(boolean[] a, boolean[] b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    public int getClientId() { return clientId; }
    public int getPlayerNetworkId() { return playerNetworkId; }
    public boolean isInGame() { return inGame; }
    public HashMap<Integer, GameObject> getEntityMap() { return entityMap; }
}