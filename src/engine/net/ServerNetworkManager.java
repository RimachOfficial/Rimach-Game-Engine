package engine.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import engine.GameConfig;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;

/**
 * Authoritative UDP game server running on a background thread.
 * <p>
 * All incoming client packets are pushed onto a
 * {@link ConcurrentLinkedQueue} and must be drained from the main game
 * thread via {@link #pollReceivedInputs()} — this keeps the networking
 * thread completely non-blocking and decoupled from the engine's
 * {@code ScriptObject} lifecycle.
 * </p>
 *
 * <h3>Server tick</h3>
 * Call {@link #serverTick(Scene, Supplier, Runnable)} at a fixed rate (e.g. 20 Hz) from the main
 * thread to process pending spawns, apply client inputs, run the scene update,
 * and broadcast world snapshots + global state to every connected client.
 * Each snapshot entry encodes: {@code int netId, float x, float y}.
 */
public class ServerNetworkManager {

    // ==========================================
    // CLIENT REPRESENTATION
    // ==========================================

    /** A connected client tracked by the server. */
    public static final class ClientEntry {
        /** Remote address (IP + port). */
        public final InetSocketAddress address;
        /** Unique network ID assigned to this client's player entity. */
        public final int netId;
        /** Timestamp (ms) of the last packet received from this client. */
        volatile long lastPacketTimeMs;

        ClientEntry(InetSocketAddress address, int netId) {
            this.address = address;
            this.netId = netId;
            this.lastPacketTimeMs = System.currentTimeMillis();
        }
    }

    // ==========================================
    // FIELDS
    // ==========================================

    private final int port;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private DatagramSocket socket;
    private Thread listenerThread;

    /** Connected clients, indexed by their netId for fast lookup. */
    private final List<ClientEntry> clients = new CopyOnWriteArrayList<>();
    /** Next available network ID (incrementing). */
    private final AtomicInteger nextNetId = new AtomicInteger(1);

    /** Non-blocking queue: decoded inputs from network thread → main thread. */
    private final ConcurrentLinkedQueue<PacketBuffer.ClientInputData> receivedInputs =
            new ConcurrentLinkedQueue<>();

    /** Non-blocking queue of new netIds that need GameObjects spawned on the main thread. */
    private final ConcurrentLinkedQueue<Integer> pendingSpawns = new ConcurrentLinkedQueue<>();

    /** Monotonically increasing tick counter for snapshot sequence numbering. */
    private int tickSequence = 0;

    /**
     * Exact (sub-pixel) position of each client-controlled player, by netId.
     * GameObject positions are whole pixels; snapshots send these values instead.
     */
    private final java.util.HashMap<Integer, float[]> playerPositions = new java.util.HashMap<>();

    /** Seconds of movement each player has been allowed since its last accepted input, by netId. */
    private final java.util.HashMap<Integer, Float> movementBudget = new java.util.HashMap<>();

    /** JSON of the player template's {@link ServerReplicated} scripts, copied onto joining players. */
    private final List<String> playerTemplateScripts = new ArrayList<>();
    private boolean hasPlayerTemplate = false;

    /** Positions of the scene's player spawners, read once when the scene is prepared. */
    private volatile List<float[]> spawnPoints = new ArrayList<>();

    /** Where the scene's placed player stood, used when there are no spawners. */
    private volatile float[] templatePosition = null;

    /** True once the scene's spawn points have been read. */
    private boolean spawnPointsCaptured = false;

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    /** Creates a server that will bind to the given port when {@link #start()} is called. */
    public ServerNetworkManager(int port) {
        this.port = port;
    }

    /** Creates a server on the default port ({@value GameConfig#DEFAULT_PORT}). */
    public ServerNetworkManager() {
        this(GameConfig.DEFAULT_PORT);
    }

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    /**
     * Starts the UDP listener on a background daemon thread.
     * Safe to call multiple times (subsequent calls are no-ops if already running).
     *
     * @throws IOException if the socket cannot be opened
     */
    public synchronized void start() throws IOException {
        if (running.get()) return;

        socket = new DatagramSocket(port);
        running.set(true);

        listenerThread = new Thread(this::listenerLoop, "Server-UDP-Listener");
        listenerThread.setDaemon(true);
        listenerThread.start();

        System.out.println("[Server] Listening on UDP port " + port);
    }

    /**
     * Gracefully stops the server. Closes the socket (which unblocks the
     * listener thread) and waits briefly for the thread to terminate.
     */
    public synchronized void stop() {
        if (!running.get()) return;
        running.set(false);

        if (socket != null && !socket.isClosed()) {
            socket.close();
        }

        if (listenerThread != null) {
            try {
                listenerThread.join(2000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            listenerThread = null;
        }

        // Clear state AFTER the thread has stopped to avoid race conditions
        clients.clear();
        receivedInputs.clear();
        pendingSpawns.clear();
        System.out.println("[Server] Stopped.");
    }

    /** Returns true if the server is currently listening. */
    public boolean isRunning() {
        return running.get();
    }

    /** Returns an unmodifiable view of connected clients. */
    public List<ClientEntry> getClients() {
        return clients;
    }

    // ==========================================
    // INPUT DRAIN (main thread)
    // ==========================================

    /**
     * Drains all client input packets received since the last call.
     * Must be called from the main game thread (e.g. at the start of
     * {@code serverTick()}).
     *
     * @return a new list of decoded inputs, empty if none pending
     */
    public List<PacketBuffer.ClientInputData> pollReceivedInputs() {
        List<PacketBuffer.ClientInputData> out = new ArrayList<>();
        PacketBuffer.ClientInputData ci;
        while ((ci = receivedInputs.poll()) != null) {
            out.add(ci);
        }
        return out;
    }

    // ==========================================
    // PENDING SPAWN DRAIN (main thread)
    // ==========================================

    /**
     * Instantiates GameObjects for newly connected clients.
     * MUST be called from the main game thread to safely modify the Scene.
     *
     * @param scene the active scene to add new GameObjects to
     */
    public void processPendingSpawns(Scene scene) {
        Integer newNetId;
        while ((newNetId = pendingSpawns.poll()) != null) {
            spawnPlayer(scene, newNetId);
        }
    }

    /**
     * Records the scene's player template. Joining players get copies of its
     * {@link ServerReplicated} scripts, with the template's field values.
     * Called automatically by {@link #stripUnsyncedComponentsFromScene(Scene)}
     * before the template is removed from the server's scene.
     *
     * @param template the object whose NetworkIdentity has {@code isLocalPlayer = true}
     */
    public void setPlayerTemplate(GameObject template) {
        playerTemplateScripts.clear();
        hasPlayerTemplate = template != null;
        if (template == null) return;
        com.google.gson.Gson gson = engine.ScriptObjectAdapter.createGson();
        for (ScriptObject script : template.getGameObjectScripts()) {
            if (script instanceof ServerReplicated) {
                playerTemplateScripts.add(gson.toJson(script, ScriptObject.class));
            }
        }
    }

    /**
     * Creates the headless server-side object for a player that just joined and
     * adds it to the scene.
     * <p>
     * It gets a {@link NetworkIdentity} with the given netId and a copy of each
     * of the player template's {@link ServerReplicated} scripts. If those don't
     * include a collider, a 50x50 collider is added so server-side game logic
     * can still detect the player. A factory registered with
     * {@link engine.EngineContext#setServerSideComponentFactory} runs last and
     * can add anything else.
     * </p>
     *
     * @param scene the active scene to add the player to
     * @param netId the player's network id
     * @return the new player object
     */
    public GameObject spawnPlayer(Scene scene, int netId) {
        float[] spawn = getSpawnPoint(netId);
        GameObject playerObj = new GameObject(
            Math.round(spawn[0]), Math.round(spawn[1]),
            "ClientPlayer_" + netId);

        // Network identity for snapshot matching
        NetworkIdentity identity = new NetworkIdentity();
        identity.netId = netId;
        identity.isLocalPlayer = false;
        playerObj.Add_Script(identity);

        com.google.gson.Gson gson = engine.ScriptObjectAdapter.createGson();
        for (String json : playerTemplateScripts) {
            try {
                ScriptObject copy = gson.fromJson(json, ScriptObject.class);
                if (copy != null) playerObj.Add_Script(copy);
            } catch (RuntimeException e) {
                System.err.println("[Server] Could not copy a player template script: " + e.getMessage());
            }
        }

        if (playerObj.GetComponent(components.UIColliderComponent.class) == null) {
            components.UIColliderComponent collider = new components.UIColliderComponent();
            collider.width = 50;
            collider.height = 50;
            collider.offsetX = -25;
            collider.offsetY = -25;
            collider.showDebug = false;
            collider.isTrigger = false;
            collider.shouldApplyForShadows = false;
            playerObj.Add_Script(collider);
        }

        java.util.function.Consumer<GameObject> factory =
            engine.EngineContext.getServerSideComponentFactory();
        if (factory != null) {
            factory.accept(playerObj);
        }

        // The server only runs server-authoritative components
        identity.stripClientLocalComponents(playerObj);

        scene.Add_GameObjects(playerObj);
        playerPositions.put(netId, new float[] {spawn[0], spawn[1]});
        System.out.println("[Server] Spawned player for client netId " + netId
            + " at (" + spawn[0] + ", " + spawn[1] + ")"
            + (hasPlayerTemplate ? " from the scene's player template" : ""));
        return playerObj;
    }

    /**
     * Where the player with this netId starts.
     * <ol>
     *   <li>The scene's {@link engine.SpawnPoint} spawners, handed out in turn.</li>
     *   <li>Otherwise, where the scene's player was placed.</li>
     *   <li>Otherwise, {@link GameConfig#DEFAULT_SPAWN_X}/{@link GameConfig#DEFAULT_SPAWN_Y}.</li>
     * </ol>
     *
     * @param netId the player's network id (1 or more)
     * @return a new {x, y} array
     */
    public float[] getSpawnPoint(int netId) {
        List<float[]> points = spawnPoints;
        if (!points.isEmpty()) {
            float[] p = points.get(Math.floorMod(netId - 1, points.size()));
            return new float[] {p[0], p[1]};
        }
        float[] placed = templatePosition;
        if (placed != null) return new float[] {placed[0], placed[1]};
        return new float[] {GameConfig.DEFAULT_SPAWN_X, GameConfig.DEFAULT_SPAWN_Y};
    }

    /**
     * Reads the scene's spawners once, and takes the player template from the
     * first spawner's player definition when no player is placed in the scene.
     */
    private void captureSpawnSetup(Scene scene) {
        if (spawnPointsCaptured) return;
        spawnPointsCaptured = true;
        spawnPoints = new ArrayList<>(engine.PlayerSpawning.findSpawnPoints(scene));
        if (!hasPlayerTemplate) {
            GameObject definition = engine.PlayerSpawning.findPlayerDefinition(scene);
            if (definition != null) {
                setPlayerTemplate(definition);
                System.out.println("[Server] Player template taken from the spawner's "
                    + definition.Get_GameObjectName());
            }
        }
    }

    /**
     * Strips unsynced (client-local) components from all networked GameObjects
     * in the scene. Call after loading a scene on the server so that only
     * server-authoritative scripts run in the headless tick.
     * <p>
     * Uses the dedicated {@link NetworkIdentity#stripClientLocalComponents(GameObject)}
     * method for clarity.
     * </p>
     *
     * <h3>Special handling for the Player template</h3>
     * The original "Player" GameObject (netId=0, isLocalPlayer=true) is a
     * client-side template that should NOT run on the server. All its synced
     * components (player controllers, CameraFollowComponent, etc.) are stripped
     * since they require client infrastructure (InputManager, Camera) that
     * doesn't exist on the headless server. Only engine.net.* infrastructure
     * is preserved, then the GameObject is removed entirely from the scene.
     *
     * @param scene the active server scene to strip
     */
    public void stripUnsyncedComponentsFromScene(Scene scene) {
        // Spawner player definitions are templates, not placed players
        engine.PlayerSpawning.takePlayerDefinitions(scene);
        java.util.List<GameObject> toRemove = new java.util.ArrayList<>();
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity == null) continue;

            if (identity.netId == 0 && identity.isLocalPlayer) {
                // Remember what joining players should copy before stripping it
                if (!hasPlayerTemplate) {
                    setPlayerTemplate(go);
                    templatePosition = new float[] {go.getGameObject_XPos(), go.getGameObject_YPos()};
                }
                // Player template — strip ALL components (including synced ones)
                // since they require client infrastructure, then remove the object.
                java.util.List<ScriptObject> scripts = go.getGameObjectScripts();
                java.util.ArrayList<ScriptObject> allToRemove = new java.util.ArrayList<>();
                for (ScriptObject s : scripts) {
                    if (s == identity) continue;
                    if (s.getClass().getName().startsWith("engine.net.")) continue;
                    allToRemove.add(s);
                }
                for (ScriptObject s : allToRemove) {
                    go.Remove_Script(s);
                }
                // After stripping all components, remove this client template
                toRemove.add(go);
            } else if (identity.netId != 0) {
                // Normal networked entity — strip only client-local components
                identity.stripClientLocalComponents(go);
            }
        }
        captureSpawnSetup(scene);

        // Remove client template objects from the scene
        for (GameObject go : toRemove) {
            System.out.println("[Server] Removing client template: " + go.Get_GameObjectName());
            scene.remove_GameObject(go);
        }

        // Validate no duplicate netIds remain in the scene after stripping.
        // Duplicate netIds cause silent corruption in snapshot broadcasts
        // where one entity's position overwrites another's.
        java.util.HashSet<Integer> seenIds = new java.util.HashSet<>();
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity id = go.GetComponent(NetworkIdentity.class);
            if (id != null && id.netId != 0) {
                if (!seenIds.add(id.netId)) {
                    System.err.println("[Server] DUPLICATE netId=" + id.netId
                        + " on GameObject \"" + go.Get_GameObjectName()
                        + "\" — this will cause teleportation bugs! "
                        + "Assign a unique netId in the scene JSON.");
                }
            }
        }
    }

    // ==========================================
    // CLIENT TIMEOUT (main thread)
    // ==========================================

    /**
     * Removes clients that haven't sent a packet within the timeout window.
     * Call once per server tick before processing inputs.
     * <p>
     * Uses {@link GameConfig#CLIENT_TIMEOUT_TICKS} × tick duration as the
     * timeout threshold. At 20 Hz, 50 ticks ≈ 2.5 seconds.
     * </p>
     *
     * @param scene the active scene (to remove stale GameObjects)
     */
    public void removeTimedOutClients(Scene scene) {
        long timeoutMs = (long) GameConfig.CLIENT_TIMEOUT_TICKS * 1000L / GameConfig.DEFAULT_TICK_RATE;
        long now = System.currentTimeMillis();
        List<ClientEntry> toRemove = new ArrayList<>();
        for (ClientEntry client : clients) {
            if (now - client.lastPacketTimeMs > timeoutMs) {
                toRemove.add(client);
            }
        }
        if (toRemove.isEmpty()) return;

        for (ClientEntry client : toRemove) {
            clients.remove(client);
            playerPositions.remove(client.netId);
            movementBudget.remove(client.netId);
            // Remove the corresponding server-side GameObject using O(1) map lookup
            GameObject go = netIdMap.get(client.netId);
            if (go != null) {
                netIdMap.remove(client.netId);
                scene.remove_GameObject(go);
            }
            System.out.println("[Server] Client timed out (netId=" + client.netId + ", address=" + client.address + ")");
        }
    }

    // ==========================================
    // CLIENT INPUT APPLICATION (main thread)
    // ==========================================

    /** HashMap for O(1) netId → GameObject lookups on the server. */
    private java.util.HashMap<Integer, GameObject> netIdMap = new java.util.HashMap<>();

    /**
     * (Re)builds the netId lookup map from the scene.
     */
    private void buildNetIdMap(Scene scene) {
        netIdMap.clear();
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            if (!go.isActive()) continue;
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity != null && identity.netId != 0) {
                netIdMap.put(identity.netId, go);
            }
        }
    }

    /**
     * Drains all pending client inputs and applies them through
     * {@link #applyInputs(Scene, List, float)}. Clients own their player's
     * movement; the server limits how far each one may move per tick.
     *
     * @param scene the active scene containing the networked GameObjects
     */
    public void applyClientInputs(Scene scene) {
        applyInputs(scene, pollReceivedInputs(), 1f / GameConfig.DEFAULT_TICK_RATE);
    }

    /**
     * Applies client-reported positions for one server tick.
     * <p>
     * Only the newest input per player counts. Each move is limited to
     * {@link GameConfig#maxPlayerStep(float)} for the time since that player's
     * last accepted input, so a modified client can't teleport. The exact
     * position is kept (see {@link #getAuthoritativePosition(int)}) and the
     * GameObject is placed on the nearest whole pixel.
     * </p>
     *
     * @param scene  the active scene
     * @param inputs inputs received since the last tick, oldest first
     * @param dtSec  length of one server tick in seconds
     */
    public void applyInputs(Scene scene, List<PacketBuffer.ClientInputData> inputs, float dtSec) {
        // Every tracked player earns one more tick of movement, input or not
        for (java.util.Map.Entry<Integer, Float> e : movementBudget.entrySet()) {
            e.setValue(Math.min(e.getValue() + dtSec, 1f));
        }
        if (inputs == null || inputs.isEmpty()) return;

        java.util.LinkedHashMap<Integer, PacketBuffer.ClientInputData> latest = new java.util.LinkedHashMap<>();
        for (PacketBuffer.ClientInputData input : inputs) {
            latest.put(input.netId, input);
        }

        // Rebuild netId map once per inputs batch
        buildNetIdMap(scene);

        for (PacketBuffer.ClientInputData input : latest.values()) {
            GameObject go = netIdMap.get(input.netId);
            if (go == null || !go.isActive()) continue;

            float[] current = playerPositions.get(input.netId);
            if (current == null
                    || Math.round(current[0]) != go.getGameObject_XPos()
                    || Math.round(current[1]) != go.getGameObject_YPos()) {
                // First input, or server-side code moved the player (e.g. a respawn)
                current = new float[] { go.getGameObject_XPos(), go.getGameObject_YPos() };
            }
            float budget = movementBudget.getOrDefault(input.netId, dtSec);
            float[] accepted = MovementValidator.clampStep(current[0], current[1],
                    input.x, input.y, GameConfig.maxPlayerStep(budget));

            playerPositions.put(input.netId, accepted);
            movementBudget.put(input.netId, 0f);
            go.setGameObject_XPos(Math.round(accepted[0]));
            go.setGameObject_YPos(Math.round(accepted[1]));
        }
    }

    /**
     * The exact position the server holds for a client-controlled player.
     *
     * @param netId the player's network id
     * @return {x, y}, or {@code null} if no input has been accepted for that player
     */
    public float[] getAuthoritativePosition(int netId) {
        float[] p = playerPositions.get(netId);
        return p == null ? null : new float[] { p[0], p[1] };
    }

    /** Position to broadcast for an entity: the exact player position when it is still current. */
    private float[] snapshotPosition(int netId, GameObject go) {
        float[] p = playerPositions.get(netId);
        if (p != null && Math.round(p[0]) == go.getGameObject_XPos()
                && Math.round(p[1]) == go.getGameObject_YPos()) {
            return p;
        }
        return new float[] { go.getGameObject_XPos(), go.getGameObject_YPos() };
    }

    // ==========================================
    // GATHER NETWORKED OBJECTS (from scene)
    // ==========================================

    /**
     * Gathers all GameObjects in the scene that have a {@link NetworkIdentity}
     * with a non-zero netId.
     *
     * @param scene the active scene
     * @return a mutable list of networked GameObjects
     */
    public List<GameObject> gatherNetworkedObjects(Scene scene) {
        List<GameObject> networked = new ArrayList<>();
        java.util.HashMap<Integer, String> seenIds = new java.util.HashMap<>();
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity != null && identity.netId != 0) {
                String existing = seenIds.get(identity.netId);
                if (existing != null) {
                    System.err.println("[Server] Skipping duplicate netId=" + identity.netId
                        + " on \"" + go.Get_GameObjectName()
                        + "\" in snapshot broadcast — already claimed by \"" + existing + "\".");
                    continue;
                }
                seenIds.put(identity.netId, go.Get_GameObjectName());
                networked.add(go);
            }
        }
        return networked;
    }

    // ==========================================
    // SERVER TICK (main thread, one complete tick)
    // ==========================================

    /**
     * Executes one complete server tick: spawn pending players, apply client inputs,
     * run the scene update pipeline, and broadcast world snapshots + global state.
     * <p>
     * Call this at a fixed rate (e.g. {@link GameConfig#DEFAULT_TICK_RATE} Hz) from the main thread.
     * </p>
     *
     * @param scene                the active scene
     * @param globalTimeProvider   supplies the current global time to broadcast (e.g. day-night time),
     *                             or null to skip global state broadcast
     * @param sceneUpdater         a callback that runs the engine's scene update pipeline once.
     *                             This avoids coupling the server to engine internals like SceneUpdater.
     */
    public void serverTick(Scene scene, Supplier<Float> globalTimeProvider, Runnable sceneUpdater) {
        // 0. Drop stale clients that haven't sent anything
        removeTimedOutClients(scene);

        // 1. Spawn any new players that just connected
        processPendingSpawns(scene);

        // 2. Apply all the movement updates sent by the clients
        applyClientInputs(scene);

        // 3. Run the standard scene update pipeline (injected to avoid engine coupling)
        if (sceneUpdater != null) {
            sceneUpdater.run();
        }

        // 4. Gather networked objects ONCE per tick and cache the result
        List<GameObject> networkedObjects = gatherNetworkedObjects(scene);

        // 5. Broadcast the updated world state to everyone with a monotonic tick sequence
        tickSequence++;
        broadcastToAll(PacketBuffer.encodeSnapshotHeader(networkedObjects.size(), tickSequence), buf -> {
            for (GameObject go : networkedObjects) {
                NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
                float[] pos = snapshotPosition(identity.netId, go);
                PacketBuffer.encodeSnapshotEntity(buf, identity.netId, pos[0], pos[1]);
            }
        });

        // 6. Broadcast component state for synced components on each networked object.
        //    All component states are collected into a single batch packet per tick
        //    to avoid sending N separate UDP datagrams (each with 20+ bytes of header overhead).
        //    Only components marked as synced=true and NOT in engine.net.* are broadcast,
        //    so that the receiving client can apply their field values.
        //    NetworkIdentity and NetworkTransform are excluded since their state
        //    is managed by the snapshot/position system.
        java.util.ArrayList<PacketBuffer.ComponentStateData> batchedStates = new java.util.ArrayList<>();
        for (GameObject go : networkedObjects) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity == null) continue;

            for (ScriptObject script : go.getGameObjectScripts()) {
                String pkg = script.getClass().getPackage().getName();
                // Skip engine.net.* components (identity, transform — handled elsewhere)
                if (pkg.startsWith("engine.net")) continue;
                // Only sync components that are server-authoritative
                if (!identity.isComponentSynced(script)) continue;

                // Serialize this component's fields into a byte array
                PacketBuffer compBuf = new PacketBuffer(512);
                script.writeSyncData(compBuf);
                byte[] fieldData = compBuf.toByteArray();

                if (fieldData.length == 0) continue;

                batchedStates.add(new PacketBuffer.ComponentStateData(
                    identity.netId,
                    script.getClass().getName(),
                    fieldData));
            }
        }
        if (!batchedStates.isEmpty()) {
            broadcastToAll(PacketBuffer.encodeComponentStateBatch(batchedStates), null);
        }

        // 7. Broadcast global state (day-night time)
        if (globalTimeProvider != null) {
            Float time = globalTimeProvider.get();
            if (time != null) {
                broadcastToAll(PacketBuffer.encodeGlobalState(time), null);
            }
        }

        // 8. Debug: log per-entity state for objects with showDebug=true
        //    Each script adds its own summary through ScriptObject.debugState().
        for (GameObject go : networkedObjects) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity == null || !identity.showDebug) continue;
            StringBuilder sb = new StringBuilder();
            sb.append("[Server Debug] Tick ").append(tickSequence)
              .append(" netId=").append(identity.netId)
              .append(" name=\"").append(go.Get_GameObjectName()).append("\"")
              .append(" pos=(").append(go.getGameObject_XPos()).append(",").append(go.getGameObject_YPos()).append(")");
            for (ScriptObject s : go.getGameObjectScripts()) {
                String state = s.debugState();
                if (state != null) {
                    sb.append(' ').append(state);
                }
            }
            System.out.println(sb.toString());
        }
    }

    // ==========================================
    // DRY BROADCAST (single send-to-clients loop)
    // ==========================================

    /**
     * Encodes a packet buffer, then sends the resulting byte array to every
     * connected client. Uses a single loop to avoid duplicating the
     * per-client send logic.
     *
     * @param header a PacketBuffer containing the packet header + fixed-size data.
     *               The buffer may be incomplete — if {@code payloadPopulator} is non-null,
     *               it will be called to write the remaining per-entity data into the buffer
     *               <b>for each tick separately</b>.
     * @param payloadPopulator optional callback that writes per-tick dynamic data into the
     *                         buffer before broadcast. If null, the header buffer is sent as-is
     *                         (e.g. for GLOBAL_STATE which has fixed size).
     */
    private void broadcastToAll(PacketBuffer header, java.util.function.Consumer<PacketBuffer> payloadPopulator) {
        if (clients.isEmpty()) return;
        if (payloadPopulator != null) {
            payloadPopulator.accept(header);
        }
        byte[] payload = header.toByteArray();
        for (ClientEntry client : clients) {
            byte[] clientBuf = new byte[payload.length];
            System.arraycopy(payload, 0, clientBuf, 0, payload.length);
            DatagramPacket pkt = new DatagramPacket(clientBuf, clientBuf.length, client.address);
            try {
                socket.send(pkt);
            } catch (IOException e) {
                System.err.println("[Server] Failed to send to " + client.address + ": " + e.getMessage());
            }
        }
    }

    // ==========================================
    // LISTENER LOOP (background thread)
    // ==========================================

    private void listenerLoop() {
        byte[] recvBuf = new byte[PacketBuffer.MAX_PACKET_SIZE];
        DatagramPacket packet = new DatagramPacket(recvBuf, recvBuf.length);

        while (running.get()) {
            try {
                packet.setData(recvBuf);
                packet.setLength(recvBuf.length);
                socket.receive(packet);

                // Copy data and dispatch
                byte[] data = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), 0, data, 0, packet.getLength());
                InetSocketAddress sender = (InetSocketAddress) packet.getSocketAddress();

                handlePacket(data, sender);
            } catch (SocketException e) {
                if (!running.get()) break; // expected on shutdown
                System.err.println("[Server] Socket error: " + e.getMessage());
            } catch (IOException e) {
                if (running.get()) {
                    System.err.println("[Server] IO error: " + e.getMessage());
                }
            }
        }
    }

    private void handlePacket(byte[] data, InetSocketAddress sender) {
        if (data == null || data.length < 1) {
            return; // Ignore empty / malformed packets
        }
        PacketBuffer buf = PacketBuffer.wrap(data);
        byte type = buf.peekType();

        switch (type) {
            case PacketBuffer.JOIN_REQ:
                handleJoinRequest(sender);
                break;

            case PacketBuffer.CLIENT_INPUT:
                handleClientInput(buf, sender);
                break;

            case PacketBuffer.PING:
                handlePing(buf, sender);
                break;

            default:
                System.err.println("[Server] Unknown packet type: 0x" + Integer.toHexString(type & 0xFF));
        }
    }

    // ---------------------------------------------------------------
    // PACKET HANDLERS
    // ---------------------------------------------------------------

    private void handleJoinRequest(InetSocketAddress sender) {
        // Check if already registered
        for (ClientEntry c : clients) {
            if (c.address.equals(sender)) {
                // Already connected — resend ack and update timeout
                c.lastPacketTimeMs = System.currentTimeMillis();
                sendJoinAck(sender, c.netId);
                return;
            }
        }

        int assignedId = nextNetId.getAndIncrement();
        ClientEntry entry = new ClientEntry(sender, assignedId);
        clients.add(entry);

        System.out.println("[Server] Client joined: " + sender + " → netId " + assignedId);

        // QUEUE THE SPAWN FOR THE MAIN THREAD
        pendingSpawns.add(assignedId);

        sendJoinAck(sender, assignedId);
    }

    private void sendJoinAck(InetSocketAddress recipient, int netId) {
        float[] spawn = getSpawnPoint(netId);
        byte[] payload = PacketBuffer.encodeJoinAck(netId, spawn[0], spawn[1]).toByteArray();
        sendUnsafe(payload, recipient);
    }

    private void handleClientInput(PacketBuffer buf, InetSocketAddress sender) {
        // Update packet timestamp for the client that sent this
        for (ClientEntry c : clients) {
            if (c.address.equals(sender)) {
                c.lastPacketTimeMs = System.currentTimeMillis();
                break;
            }
        }
        // Use the single DRY decode path from PacketBuffer
        receivedInputs.add(PacketBuffer.decodeClientInput(buf));
    }

    /**
     * Handles a PING request by echoing the client's timestamp back in a
     * PING_ACK so the client can measure round-trip time. Also refreshes
     * the sender's timeout timestamp (any packet proves liveness).
     */
    private void handlePing(PacketBuffer buf, InetSocketAddress sender) {
        // Update packet timestamp for the client that sent this
        for (ClientEntry c : clients) {
            if (c.address.equals(sender)) {
                c.lastPacketTimeMs = System.currentTimeMillis();
                break;
            }
        }
        buf.readByte(); // skip header
        long sentTimeMs = buf.readLong();
        sendUnsafe(PacketBuffer.encodePingAck(sentTimeMs).toByteArray(), sender);
    }

    // ---------------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------------

    private void sendUnsafe(byte[] payload, InetSocketAddress recipient) {
        try {
            socket.send(new DatagramPacket(payload, payload.length, recipient));
        } catch (IOException e) {
            System.err.println("[Server] Send error to " + recipient + ": " + e.getMessage());
        }
    }
}