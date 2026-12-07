package engine.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import engine.GameObject;
import engine.Scene;

/**
 * UDP client that connects to an authoritative server and receives
 * world-snapshot packets.
 * <p>
 * The listener runs on a background daemon thread. Decoded snapshots are
 * pushed onto a {@link ConcurrentLinkedQueue} and must be drained from the
 * main game thread via {@link #pollReceivedSnapshots()}.
 * </p>
 *
 * <h3>Ping / RTT measurement</h3>
 * The client periodically sends {@link PacketBuffer#PING} packets carrying a
 * client-side timestamp (ms). The server echoes the same timestamp back in a
 * {@link PacketBuffer#PING_ACK} so the client can compute round-trip time.
 * Call {@link #sendPing()} from the main thread at a fixed interval;
 * {@link #getLastPingMs()} returns the most recent measured RTT.
 *
 * <h3>Usage</h3>
 * <ol>
 *   <li>Call {@link #connect(String, int)} with the server address.</li>
 *   <li>Each frame, call {@link #sendClientInput(float, float, int, int, int, int)}
 *       to send the local player's input intents.</li>
 *   <li>Each frame, call {@link #pollReceivedSnapshots()} and iterate
 *       the returned list, finding matching {@link GameObject}s by netId
 *       and pushing positions onto their {@link NetworkTransform}.</li>
 *   <li>Call {@link #disconnect()} on shutdown.</li>
 * </ol>
 */
public class ClientNetworkManager {

    // ==========================================
    // FIELDS
    // ==========================================

    private final AtomicBoolean running = new AtomicBoolean(false);
    private DatagramSocket socket;
    private Thread listenerThread;
    private InetSocketAddress serverAddress;

    /** Non-blocking queue: decoded snapshots from network thread → main thread. */
    private final ConcurrentLinkedQueue<PacketBuffer.SnapshotEntryData> receivedSnapshots =
            new ConcurrentLinkedQueue<>();

    /** Non-blocking queue: decoded component state from network thread → main thread. */
    private final ConcurrentLinkedQueue<PacketBuffer.ComponentStateData> receivedComponentStates =
            new ConcurrentLinkedQueue<>();

    /** Our assigned network ID (set after JOIN_ACK). */
    private volatile int assignedNetId = 0;

    /** Default time to wait for the server's JOIN_ACK. */
    public static final long DEFAULT_JOIN_TIMEOUT_MS = 3000;

    /** JOIN_REQ is sent this many times (spread over the timeout) in case a UDP packet is lost. */
    public static final int JOIN_ATTEMPTS = 3;

    private volatile long joinTimeoutMs = DEFAULT_JOIN_TIMEOUT_MS;

    /** Completed by the listener thread when the JOIN_ACK arrives. */
    private volatile java.util.concurrent.CompletableFuture<PacketBuffer.JoinAckData> joinAnswer;

    /** Where the server spawned our player (sent in JOIN_ACK by current servers). */
    private volatile boolean hasSpawnPosition = false;
    private volatile float spawnX = 0f;
    private volatile float spawnY = 0f;

    /** Most recent day-night cycle time from server (GLOBAL_STATE packet). */
    private volatile float serverDayNightTime = 0f;
    /** True if at least one GLOBAL_STATE packet has been received. */
    private volatile boolean hasServerDayNightTime = false;
    /** A GLOBAL_STATE time that hasn't been applied to the scene yet. */
    private final java.util.concurrent.atomic.AtomicReference<Float> pendingServerTime =
        new java.util.concurrent.atomic.AtomicReference<>();

    /** Factory for spawning remote player representations. */
    private RemotePlayerFactory remotePlayerFactory = new RemotePlayerFactory();

    // ==========================================
    // PING / RTT STATE
    // ==========================================

    /** Timestamp (ms) of the last PING sent and not yet acknowledged. */
    private volatile long lastPingSentMs = 0L;
    /** Whether a PING is currently in flight. */
    private volatile boolean pingPending = false;
    /** Most recent round-trip time in milliseconds, or -1 if never measured. */
    private volatile float lastPingMs = -1f;
    /** Timestamp (ms) of the last successful PING_ACK. */
    private volatile long lastPingAckMs = 0L;

    // ==========================================
    // PACKET COUNTERS (for debug overlay)
    // ==========================================

    private final java.util.concurrent.atomic.AtomicLong packetsSent = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong packetsReceived = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong pingsSent = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong pingsReceived = new java.util.concurrent.atomic.AtomicLong();

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    /**
     * Connects to a UDP server at the given host and port.
     * <p>
     * Sends a {@link PacketBuffer#JOIN_REQ} and blocks (without using the CPU)
     * until the listener thread receives the {@link PacketBuffer#JOIN_ACK}, or
     * the join timeout passes. Because UDP can lose packets, the request is
     * sent up to {@value #JOIN_ATTEMPTS} times, spread over the timeout.
     * </p>
     *
     * @param host server hostname or IP
     * @param port server UDP port
     * @return true if the connection was established and a netId was assigned
     */
    public boolean connect(String host, int port) {
        if (running.get()) {
            System.out.println("[Client] Already connected.");
            return true;
        }

        try {
            socket = new DatagramSocket(); // ephemeral port
            serverAddress = new InetSocketAddress(host, port);
            java.util.concurrent.CompletableFuture<PacketBuffer.JoinAckData> answer =
                new java.util.concurrent.CompletableFuture<>();
            joinAnswer = answer;
            running.set(true);

            // Start listener thread
            listenerThread = new Thread(this::listenerLoop, "Client-UDP-Listener");
            listenerThread.setDaemon(true);
            listenerThread.start();

            PacketBuffer.JoinAckData ack = awaitJoinAck(answer);

            if (ack == null || assignedNetId == 0) {
                System.err.println("[Client] Timed out waiting for JOIN_ACK from " + host + ":" + port);
                disconnect();
                return false;
            }

            System.out.println("[Client] Connected to " + host + ":" + port
                    + " — assigned netId " + assignedNetId);
            return true;

        } catch (IOException e) {
            System.err.println("[Client] Connection failed: " + e.getMessage());
            disconnect();
            return false;
        }
    }

    /**
     * Sends JOIN_REQ and waits for the listener thread to complete {@code answer}.
     *
     * @return the JOIN_ACK, or {@code null} on timeout or interruption
     */
    private PacketBuffer.JoinAckData awaitJoinAck(
            java.util.concurrent.CompletableFuture<PacketBuffer.JoinAckData> answer) {
        long perAttemptMs = Math.max(1, joinTimeoutMs / JOIN_ATTEMPTS);
        for (int attempt = 0; attempt < JOIN_ATTEMPTS; attempt++) {
            PacketBuffer joinReq = new PacketBuffer(1);
            joinReq.writeByte(PacketBuffer.JOIN_REQ);
            sendUnsafe(joinReq);
            try {
                return answer.get(perAttemptMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                // no answer yet: send the request again
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException e) {
                return null;
            }
        }
        return null;
    }

    /**
     * Sets how long {@link #connect(String, int)} waits for the server to answer.
     *
     * @param timeoutMs the timeout in milliseconds
     */
    public void setJoinTimeoutMs(long timeoutMs) {
        joinTimeoutMs = Math.max(1, timeoutMs);
    }

    /** True when the server told us where our player spawns. */
    public boolean hasSpawnPosition() {
        return hasSpawnPosition;
    }

    /** The spawn x the server sent (valid when {@link #hasSpawnPosition()}). */
    public float getSpawnX() {
        return spawnX;
    }

    /** The spawn y the server sent (valid when {@link #hasSpawnPosition()}). */
    public float getSpawnY() {
        return spawnY;
    }

    /**
     * Gets the scene's local player ready after connecting: creates or places
     * it with the scene's spawners ({@link engine.PlayerSpawning}), moves it to
     * the spawn point the server sent, and gives it our netId.
     *
     * @param scene the client's active scene
     * @return the local player, or {@code null} if the scene has none
     */
    public GameObject placeLocalPlayer(Scene scene) {
        GameObject player = engine.PlayerSpawning.prepareLocalPlay(scene);
        if (player == null) player = findLocalPlayer(scene);
        if (player == null) return null;
        if (hasSpawnPosition) {
            engine.PlayerSpawning.moveTo(player, Math.round(spawnX), Math.round(spawnY));
        }
        NetworkIdentity ni = player.GetComponent(NetworkIdentity.class);
        if (ni == null) {
            // A player defined without networking still needs to send input
            ni = new NetworkIdentity();
            ni.isLocalPlayer = true;
            player.Add_Script(ni);
        }
        ni.netId = assignedNetId;
        return player;
    }

    /**
     * Disconnects from the server. Closes the socket (unblocks the listener)
     * and resets state.
     */
    public void disconnect() {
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

        // Clear state AFTER thread has stopped to avoid race conditions
        java.util.concurrent.CompletableFuture<PacketBuffer.JoinAckData> answer = joinAnswer;
        if (answer != null) answer.cancel(false);
        joinAnswer = null;
        assignedNetId = 0;
        hasSpawnPosition = false;
        receivedSnapshots.clear();
        receivedComponentStates.clear();
        lastPingMs = -1f;
        pingPending = false;
        System.out.println("[Client] Disconnected.");
    }

    /** Returns true if the client is connected and listening. */
    public boolean isConnected() {
        return running.get();
    }

    /** Returns the netId assigned by the server, or 0 if not yet joined. */
    public int getAssignedNetId() {
        return assignedNetId;
    }

    /** Returns the {@link RemotePlayerFactory} used for spawning remote players. */
    public RemotePlayerFactory getRemotePlayerFactory() {
        return remotePlayerFactory;
    }

    /** Replaces the default {@link RemotePlayerFactory}. Call before connect() or before remote players join. */
    public void setRemotePlayerFactory(RemotePlayerFactory factory) {
        if (factory != null) {
            this.remotePlayerFactory = factory;
        }
    }

    // ==========================================
    // PING / STATS (thread-safe getters)
    // ==========================================

    /**
     * Sends a PING request to the server carrying the current timestamp.
     * The server echoes the timestamp back in a PING_ACK which the listener
     * thread uses to compute round-trip time. If a ping is already in flight,
     * this call is a no-op.
     * <p>
     * Call this from the main thread at a fixed interval (e.g. every 0.5 s).
     * </p>
     */
    public void sendPing() {
        if (!running.get() || serverAddress == null) return;
        if (pingPending) return; // don't stack unacknowledged pings

        long sentMs = System.currentTimeMillis();
        pingPending = true;
        lastPingSentMs = sentMs;
        pingsSent.incrementAndGet();
        sendUnsafe(PacketBuffer.encodePing(sentMs));
    }

    /** Returns the most recent round-trip time in ms, or -1 if never measured. */
    public float getLastPingMs() {
        return lastPingMs;
    }

    /** Returns true if a ping is currently in flight (sent but not yet acked). */
    public boolean isPingPending() {
        return pingPending;
    }

    /** Returns true if at least one ping RTT has been measured. */
    public boolean hasPing() {
        return lastPingMs >= 0f;
    }

    /** Returns the timestamp (ms) of the last successful PING_ACK, or 0 if none. */
    public long getLastPingAckMs() {
        return lastPingAckMs;
    }

    /** Returns the total number of packets sent (including pings). */
    public long getPacketsSent() {
        return packetsSent.get();
    }

    /** Returns the total number of packets received (including ping acks). */
    public long getPacketsReceived() {
        return packetsReceived.get();
    }

    /** Returns the total number of pings sent. */
    public long getPingsSent() {
        return pingsSent.get();
    }

    /** Returns the total number of ping acks received. */
    public long getPingsReceived() {
        return pingsReceived.get();
    }

    // ==========================================
    // SENDING (main thread)
    // ==========================================

    /**
     * Sends a {@link PacketBuffer#CLIENT_INPUT} packet to the server.
     * <p>
     * Call this every frame from the main game thread with the local
     * player's input state and current position.
     * The server trusts these coordinates and applies them directly
     * ("Trust the Client" movement model).
     * </p>
     *
     * @param playerX   local player's current X position
     * @param playerY   local player's current Y position
     * @param keyMask   bitmask of currently-held keys (0 = none)
     * @param mouseMask bitmask of mouse buttons (0 = none)
     * @param mouseX    mouse X in game coordinates
     * @param mouseY    mouse Y in game coordinates
     */
    public void sendClientInput(float playerX, float playerY, int keyMask, int mouseMask, int mouseX, int mouseY) {
        if (!running.get() || serverAddress == null) return;

        PacketBuffer buf = PacketBuffer.encodeClientInput(assignedNetId, playerX, playerY,
                keyMask, mouseMask, mouseX, mouseY);
        sendUnsafe(buf);
    }

    // ==========================================
    // RECEIVING (main thread drain)
    // ==========================================

    /**
     * Drains all decoded snapshot entries received since the last call.
     * Must be called from the main game thread.
     *
     * @return a new list of snapshot entries, empty if none pending
     */
    public java.util.List<PacketBuffer.SnapshotEntryData> pollReceivedSnapshots() {
        java.util.List<PacketBuffer.SnapshotEntryData> out = new java.util.ArrayList<>();
        PacketBuffer.SnapshotEntryData se;
        while ((se = receivedSnapshots.poll()) != null) {
            out.add(se);
        }
        return out;
    }

    // ==========================================
    // APPLY SNAPSHOT TO SCENE (convenience, main thread)
    // ==========================================

    /**
     * Drains pending snapshots and applies them to the scene.
     * Equivalent to calling {@link #pollReceivedSnapshots()} then
     * {@link #applySnapshotEntries(java.util.List, Scene)}.
     * <p>
     * Call this from the main thread once per frame.
     * </p>
     *
     * @param scene the active scene to search for GameObjects / add new ones
     */
    public void applySnapshotsToScene(Scene scene) {
        java.util.List<PacketBuffer.SnapshotEntryData> entries = pollReceivedSnapshots();
        if (entries.isEmpty()) return;
        applySnapshotEntries(entries, scene);
    }

    /**
     * Applies a list of snapshot entries to the scene, spawning missing entities.
     * Separated from {@link #pollReceivedSnapshots()} so callers can inspect
     * entries before applying if needed.
     *
     * @param entries snapshot entries to apply
     * @param scene   the active scene
     */
    /**
     * HashMap for O(1) netId → GameObject lookups.
     * Built lazily by {@link #buildNetIdMap(Scene)} and used by
     * {@link #applySnapshotEntries} instead of O(N) linear scans.
     */
    private java.util.HashMap<Integer, GameObject> netIdMap = new java.util.HashMap<>();

    /**
     * (Re)builds the netId lookup map from the scene.
     * Call whenever the scene's networked objects change.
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

    public void applySnapshotEntries(java.util.List<PacketBuffer.SnapshotEntryData> entries, Scene scene) {
        if (entries == null || entries.isEmpty()) return;

        long tick = System.nanoTime();

        // Rebuild netId map for O(1) lookups
        buildNetIdMap(scene);

        for (PacketBuffer.SnapshotEntryData se : entries) {
            // Skip local player — its position is driven by local input, not server snapshots
            if (se.netId == this.assignedNetId) {
                continue;
            }

            // 1. Search for existing GameObject via O(1) map lookup
            GameObject go = netIdMap.get(se.netId);
            if (go != null && go.isActive()) {
                NetworkTransform nt = go.GetComponent(NetworkTransform.class);
                if (nt != null) {
                    nt.pushSnapshot(tick, se.x, se.y);
                }
            } else {
                // 2. If it doesn't exist locally, SPAWN IT!
                remotePlayerFactory.spawnRemotePlayer(se, scene, tick,
                    () -> findLocalPlayer(scene));
            }
        }
    }

    // ==========================================
    // SCENE STRIPPING (called after scene load, before network loop)
    // ==========================================

    /**
     * Strips remote-player objects from the scene.
     * Objects with netId >= THRESHOLD_PREASSIGNED are kept (pre-configured entities
     * like enemies). Remote player objects (netId in 1..THRESHOLD_PREASSIGNED-1,
     * isLocalPlayer=false) are removed since they will be re-spawned by snapshots.
     *
     * @param scene the scene to strip
     */
    public static void stripRemotePlayerObjects(Scene scene) {
        java.util.List<GameObject> toRemove = new java.util.ArrayList<>();
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity ni = go.GetComponent(NetworkIdentity.class);
            if (ni != null && !ni.isLocalPlayer && ni.netId > 0 && ni.netId < PacketBuffer.THRESHOLD_PREASSIGNED) {
                toRemove.add(go);
            }
        }
        for (GameObject go : toRemove) {
            scene.remove_GameObject(go);
            System.out.println("[Client] Removed remote networked object: " + go.Get_GameObjectName());
        }
    }

    /**
     * Marks server-authoritative (synced) components as remote proxies on pre-assigned entities
     * (netId >= THRESHOLD_PREASSIGNED) on the client.
     * <p>
     * Pre-assigned entities like enemies have server-running AI components
     * (e.g. enemy AI) that must NOT run their local Update/FixedUpdate on the client,
     * because the server broadcasts their state via COMPONENT_STATE packets.
     * This call marks those synced components as remote proxies so they remain
     * on the client (to receive state from packets) but their lifecycle methods
     * are skipped by the engine loops.
     * </p>
     *
     * @param scene the scene to mark
     */
    public static void markPreAssignedSyncedComponents(Scene scene) {
        int markedCount = 0;
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity != null && identity.netId >= PacketBuffer.THRESHOLD_PREASSIGNED) {
                identity.markScriptsAsRemoteProxies(go);
                markedCount++;
            }
        }
        if (markedCount > 0) {
            System.out.println("[Client] Marked server-synced components as remote proxies on " + markedCount + " pre-assigned entities.");
        }
    }

    /**
     * @deprecated Replaced by {@link #markPreAssignedSyncedComponents(Scene)}.
     * Components are now kept on the client as remote proxies instead of being stripped.
     */
    @Deprecated
    public static void stripPreAssignedSyncedComponents(Scene scene) {
        markPreAssignedSyncedComponents(scene);
    }

    /**
     * Finds the local player GameObject in the scene by looking for
     * a NetworkIdentity with isLocalPlayer=true.
     */
    public static GameObject findLocalPlayer(Scene scene) {
        for (GameObject go : scene.getAllGameObjectsFlat()) {
            NetworkIdentity ni = go.GetComponent(NetworkIdentity.class);
            if (ni != null && ni.isLocalPlayer) {
                return go;
            }
        }
        return null;
    }

    // ==========================================
    // COMPONENT STATE APPLICATION (main thread)
    // ==========================================

    /**
     * Drains pending COMPONENT_STATE packets and applies their field data
     * to matching GameObjects in the scene. Call once per frame after
     * {@link #applySnapshotsToScene(Scene)}.
     * <p>
     * For each packet, finds the GameObject with matching netId, locates
     * the component by class name, and calls {@link ScriptObject#readSyncData(PacketBuffer)}
     * to apply the field values.
     * </p>
     *
     * @param scene the active scene
     */
    public void applyComponentStates(Scene scene) {
        PacketBuffer.ComponentStateData cs;
        while ((cs = receivedComponentStates.poll()) != null) {
            // Find the GameObject with matching netId
            for (GameObject go : scene.getAllGameObjectsFlat()) {
                if (!go.isActive()) continue;
                NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
                if (identity == null || identity.netId != cs.netId) continue;

                // Find the matching component by class name
                for (engine.ScriptObject script : go.getGameObjectScripts()) {
                    if (script.getClass().getName().equals(cs.className)) {
                        // Wrap field data in a PacketBuffer and deserialize
                        PacketBuffer fieldBuf = PacketBuffer.wrap(cs.fieldData);
                        script.readSyncData(fieldBuf);
                        break;
                    }
                }
                break; // found the GameObject
            }
        }
    }

    /**
     * Drains pending component states and applies them in a single call.
     * Equivalent to calling {@link #applyComponentStates(Scene)}.
     */
    public void applyComponentStatesToScene(Scene scene) {
        if (scene == null) return;
        applyComponentStates(scene);
    }

    /** Sets the scene's clock to the server's day/night time, if a new one arrived. */
    public void applyServerTimeToScene(Scene scene) {
        Float time = pendingServerTime.getAndSet(null);
        if (time != null) engine.ScriptHooks.setGlobalTime(scene, time);
    }

    // ==========================================
    // GLOBAL STATE HANDLERS
    // ==========================================

    /** Returns the most recent server day-night cycle time. */
    public float getServerDayNightTime() {
        return serverDayNightTime;
    }

    /** Returns true if at least one GLOBAL_STATE packet has been received. */
    public boolean hasServerDayNightTime() {
        return hasServerDayNightTime;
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

                byte[] data = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), 0, data, 0, packet.getLength());

                packetsReceived.incrementAndGet();
                handlePacket(data);
            } catch (SocketException e) {
                if (!running.get()) break;
                System.err.println("[Client] Socket error: " + e.getMessage());
            } catch (IOException e) {
                if (running.get()) {
                    System.err.println("[Client] IO error: " + e.getMessage());
                }
            }
        }
    }

    private void handlePacket(byte[] data) {
        if (data == null || data.length < 1) {
            return;
        }
        PacketBuffer buf = PacketBuffer.wrap(data);
        byte type = buf.peekType();

        switch (type) {
            case PacketBuffer.JOIN_ACK:
                handleJoinAck(buf);
                break;

            case PacketBuffer.WORLD_SNAPSHOT:
                handleWorldSnapshot(buf);
                break;

            case PacketBuffer.GLOBAL_STATE:
                handleGlobalState(buf);
                break;

            case PacketBuffer.COMPONENT_STATE:
                handleComponentState(buf);
                break;

            case PacketBuffer.COMPONENT_STATE_BATCH:
                handleComponentStateBatch(buf);
                break;

            case PacketBuffer.PING_ACK:
                handlePingAck(buf);
                break;

            default:
                // Silently ignore unknown types
                break;
        }
    }

    private void handleComponentState(PacketBuffer buf) {
        PacketBuffer.ComponentStateData cs = PacketBuffer.decodeComponentState(buf);
        if (cs != null) {
            receivedComponentStates.add(cs);
        }
    }

    private void handleComponentStateBatch(PacketBuffer buf) {
        java.util.List<PacketBuffer.ComponentStateData> entries =
            PacketBuffer.decodeComponentStateBatch(buf);
        for (PacketBuffer.ComponentStateData cs : entries) {
            if (cs != null) {
                receivedComponentStates.add(cs);
            }
        }
    }

    // ---------------------------------------------------------------
    // PACKET HANDLERS
    // ---------------------------------------------------------------

    private void handleJoinAck(PacketBuffer buf) {
        PacketBuffer.JoinAckData ack = PacketBuffer.decodeJoinAck(buf);
        if (ack == null || ack.netId <= 0) return;
        this.spawnX = ack.spawnX;
        this.spawnY = ack.spawnY;
        this.hasSpawnPosition = ack.hasSpawn;
        this.assignedNetId = ack.netId;
        java.util.concurrent.CompletableFuture<PacketBuffer.JoinAckData> answer = joinAnswer;
        if (answer != null) answer.complete(ack);
    }

    /**
     * Last received tick sequence number for out-of-order packet rejection.
     * Used by handleWorldSnapshot to discard stale snapshots.
     */
    private int lastTickSequence = 0;

    private void handleWorldSnapshot(PacketBuffer buf) {
        buf.readByte(); // skip header type byte

        // Read tick sequence and reject out-of-order packets
        int tickSequence = PacketBuffer.decodeSnapshotTickSequence(buf);
        if (tickSequence > 0 && tickSequence <= lastTickSequence) {
            // Discard stale / out-of-order snapshot on the listener thread
            // to avoid filling the queue with obsolete data
            return;
        }
        if (tickSequence > 0) {
            lastTickSequence = tickSequence;
        }

        java.util.List<PacketBuffer.SnapshotEntryData> entries =
                PacketBuffer.decodeSnapshotPayload(buf);
        for (PacketBuffer.SnapshotEntryData se : entries) {
            receivedSnapshots.add(se);
        }
    }

    private void handleGlobalState(PacketBuffer buf) {
        buf.readByte(); // skip header
        this.serverDayNightTime = buf.readFloat();
        this.hasServerDayNightTime = true;
        this.pendingServerTime.set(this.serverDayNightTime);
    }

    /**
     * Handles a PING_ACK from the server. The echoed timestamp is the one
     * originally sent by {@link #sendPing()}; subtracting it from the current
     * time yields the round-trip time.
     */
    private void handlePingAck(PacketBuffer buf) {
        buf.readByte(); // skip header
        long echoedSentMs = buf.readLong();
        if (echoedSentMs == lastPingSentMs && pingPending) {
            long nowMs = System.currentTimeMillis();
            lastPingMs = Math.max(0f, (float) (nowMs - echoedSentMs));
            lastPingAckMs = nowMs;
            pingPending = false;
            pingsReceived.incrementAndGet();
        }
    }

    // ---------------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------------

    private void sendUnsafe(PacketBuffer buf) {
        byte[] payload = buf.toByteArray();
        try {
            socket.send(new DatagramPacket(payload, payload.length, serverAddress));
            packetsSent.incrementAndGet();
        } catch (IOException e) {
            System.err.println("[Client] Send error: " + e.getMessage());
        }
    }
}