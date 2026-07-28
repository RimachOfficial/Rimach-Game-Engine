package engine.net;

import engine.CollisionSystem;
import engine.EngineContext;
import engine.GameLoop;
import engine.GameObject;
import engine.Scene;
import engine.SceneUpdater;
import engine.TimerManager;
import engine.net.NetPacket.*;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Headless dedicated server for the Rimach Engine.
 * <p>
 * Runs the full game simulation (physics, AI, collisions) at 60 Hz
 * but with zero graphics, audio, or input processing. Clients connect
 * via TCP, send their inputs, and receive world state snapshots at 15 Hz.
 * </p>
 *
 * <p>Launch with:
 * <pre>{@code
 * java -cp build/classes:lib/gson-2.14.0.jar \
 *     engine.net.GameServer --scene scenes/demo_scene.json --port 54555
 * }</pre>
 * </p>
 */
public class GameServer {

    private static final int DEFAULT_PORT = 54555;
    private static final int BROADCAST_INTERVAL_TICKS = 4; // 15 Hz at 60 Hz update

    private int port;
    private Scene activeScene;
    private CollisionSystem collisionSystem;
    private GameLoop gameLoop;
    private boolean running = false;

    /** Next available network ID. */
    private int nextNetworkId = 1;

    /** Player info mapped by client ID. */
    private final HashMap<Integer, PlayerInfo> players = new HashMap<>();

    /** Input buffer: clientId → most recent input packet. */
    private final HashMap<Integer, Input> inputBuffer = new HashMap<>();

    /** Tick counter for broadcast throttling. */
    private int tickCount = 0;

    private long lastBroadcastLog = System.currentTimeMillis();

    private static class PlayerInfo {
        int clientId;
        String playerName;
        GameObject playerObject;
        int playerNetworkId;

        PlayerInfo(int clientId, String name) {
            this.clientId = clientId;
            this.playerName = name;
        }
    }

    // ==========================================
    // MAIN
    // ==========================================

    public static void main(String[] args) {
        String scenePath = "scenes/demo_scene.json";
        int port = DEFAULT_PORT;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--scene": if (i + 1 < args.length) scenePath = args[++i]; break;
                case "--port":  if (i + 1 < args.length) port = Integer.parseInt(args[++i]); break;
                case "--help": case "-h":
                    System.out.println("Usage: GameServer --scene <file> --port <port>");
                    return;
                default:
                    System.err.println("Unknown: " + args[i]);
                    return;
            }
        }

        System.out.println("=============================================");
        System.out.println("  Rimach Engine — Dedicated Game Server");
        System.out.println("=============================================");
        System.out.println("  Scene: " + scenePath);
        System.out.println("  Port:  " + port);
        System.out.println("=============================================");

        try {
            GameServer server = new GameServer(scenePath, port);
            server.start();
        } catch (Exception e) {
            System.err.println("FATAL: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    public GameServer(String scenePath, int port) {
        this.port = port;
        System.out.println("[Server] Loading scene: " + scenePath);
        this.activeScene = Scene.loadScene(scenePath);
        if (this.activeScene == null) {
            throw new RuntimeException("Failed to load scene: " + scenePath);
        }
        System.out.println("[Server] Scene loaded: " + activeScene.getName()
            + " (" + activeScene.getCachedFlatList().size() + " objects)");
        this.collisionSystem = new CollisionSystem();
        EngineContext.initialize(collisionSystem, activeScene);
    }

    public void start() throws IOException {
        if (running) return;
        running = true;

        NetworkManager net = NetworkManager.getInstance();

        // Register listeners — no `Connection` arg, just the packet
        net.onJoinRequest(this::handleJoinRequest);
        net.onInput(this::handleInput);
        net.onDisconnected(this::handleDisconnect);

        net.startServer(port);
        assignInitialNetworkIds();

        gameLoop = new GameLoop(this::serverTick);
        gameLoop.start(() -> {}); // no render

        System.out.println("[Server] Running on port " + port + ". Ctrl+C to stop.");
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop));

        // Keep the main thread alive — GameLoop is daemon (needed for GUI),
        // but in headless mode the JVM would exit without a non-daemon thread.
        // The shutdown hook sets running=false, breaking this loop.
        try {
            while (running) {
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void stop() {
        if (!running) return;
        running = false;
        if (gameLoop != null) { gameLoop.stop(); gameLoop = null; }
        NetworkManager.getInstance().stop();
        System.out.println("[Server] Stopped.");
    }

    // ==========================================
    // SERVER TICK
    // ==========================================

    private void serverTick(float deltaSec) {
        processInputs();
        collisionSystem.clear();
        SceneUpdater.updateFrame(collisionSystem, activeScene);
        TimerManager.update(deltaSec);

        tickCount++;
        if (tickCount >= BROADCAST_INTERVAL_TICKS) {
            tickCount = 0;
            broadcastWorldState();
        }

        long now = System.currentTimeMillis();
        if (now - lastBroadcastLog > 10000) {
            lastBroadcastLog = now;
            System.out.println("[Server] Clients: " + NetworkManager.getInstance().getClientCount()
                + " | NetObjects: " + NetEntityComponent.getAllNetworkedObjects().size());
        }
    }

    private void processInputs() {
        // Inputs are already buffered. In a full implementation,
        // each player's input would be injected into their movement script.
    }

    // ==========================================
    // BROADCAST
    // ==========================================

    private void broadcastWorldState() {
        NetworkManager net = NetworkManager.getInstance();
        if (!net.isServer() || net.getClientCount() == 0) return;

        List<GameObject> objects = NetEntityComponent.getAllNetworkedObjects();
        EntityState[] states = new EntityState[objects.size()];
        for (int i = 0; i < objects.size(); i++) {
            NetEntityComponent nc = objects.get(i).GetComponent(NetEntityComponent.class);
            if (nc != null) states[i] = nc.toEntityState(objects.get(i));
        }

        WorldSnapshot snap = new WorldSnapshot();
        snap.tick = System.currentTimeMillis();
        snap.serverFps = 60;
        snap.entities = states;
        net.broadcast(snap);
    }

    // ==========================================
    // JOIN / LEAVE
    // ==========================================

    private void handleJoinRequest(JoinRequest request) {
        int clientId = NetworkManager.getInstance().assignClientId();
        PlayerInfo player = new PlayerInfo(clientId, request.playerName);
        players.put(clientId, player);

        GameObject playerObj = spawnPlayer(clientId, request.prefabName);
        player.playerObject = playerObj;
        player.playerNetworkId = playerObj.GetComponent(NetEntityComponent.class).networkId;

        // The clientId IS the connectionId for this simple mapping
        // (assigned in order of connection). We broadcast JoinAccept to all
        // and the matching client picks it up by matching clientId.
        JoinAccept accept = new JoinAccept();
        accept.clientId = clientId;
        accept.playerNetworkId = player.playerNetworkId;
        accept.serverTick = System.currentTimeMillis();
        accept.sceneName = activeScene.getName();
        NetworkManager.getInstance().broadcast(accept);

        // Notify others
        GameEvent joinEvent = new GameEvent();
        joinEvent.eventType = "PLAYER_JOINED";
        joinEvent.senderId = clientId;
        joinEvent.payload = "{\"name\":\"" + request.playerName + "\"}";
        NetworkManager.getInstance().broadcast(joinEvent);

        SpawnObject spawn = new SpawnObject();
        spawn.networkId = player.playerNetworkId;
        spawn.prefabName = request.prefabName;
        spawn.x = playerObj.getGameObject_XPos();
        spawn.y = playerObj.getGameObject_YPos();
        spawn.ownerClientId = clientId;
        NetworkManager.getInstance().broadcast(spawn);

        System.out.println("[Server] Player '" + request.playerName + "' joined as client " + clientId);
    }

    private void handleDisconnect(Integer clientId) {
        if (clientId < 0) return;
        PlayerInfo player = players.remove(clientId);
        if (player == null) return;

        if (player.playerObject != null) activeScene.remove_GameObject(player.playerObject);
        inputBuffer.remove(clientId);

        DespawnObject despawn = new DespawnObject();
        despawn.networkId = player.playerNetworkId;
        NetworkManager.getInstance().broadcast(despawn);

        System.out.println("[Server] Client " + clientId + " disconnected.");
    }

    private void handleInput(Input input) {
        inputBuffer.put(input.clientId, input);
    }

    // ==========================================
    // SPAWNING
    // ==========================================

    private GameObject spawnPlayer(int clientId, String prefabName) {
        int spawnX = 100 + (clientId * 50);
        int spawnY = 100 + (clientId * 50);
        GameObject spawnPoint = GameObject.Find("SpawnPoint");
        if (spawnPoint != null) {
            spawnX = spawnPoint.getGameObject_XPos() + (clientId * 40);
            spawnY = spawnPoint.getGameObject_YPos();
        }

        GameObject obj = new GameObject(spawnX, spawnY, "Player_" + clientId);
        NetEntityComponent netComp = new NetEntityComponent();
        netComp.networkId = allocateNetworkId();
        netComp.ownerClientId = clientId;
        netComp.prefabName = prefabName;
        obj.Add_Script(netComp);
        activeScene.Add_GameObjects(obj);
        return obj;
    }

    public synchronized int allocateNetworkId() { return nextNetworkId++; }

    private void assignInitialNetworkIds() {
        for (GameObject obj : activeScene.getCachedFlatList()) {
            NetEntityComponent nc = obj.GetComponent(NetEntityComponent.class);
            if (nc != null && nc.networkId < 0) nc.networkId = allocateNetworkId();
        }
        System.out.println("[Server] Assigned " + nextNetworkId + " network IDs.");
    }

    public boolean isRunning() { return running; }
    public int getPlayerCount() { return players.size(); }
    public Scene getActiveScene() { return activeScene; }
}