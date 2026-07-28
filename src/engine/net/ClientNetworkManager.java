package engine.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import engine.GameObject;
import engine.LightSystem;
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
 * <h3>Usage</h3>
 * <ol>
 *   <li>Call {@link #connect(String, int)} with the server address.</li>
 *   <li>Each frame, call {@link #sendClientInput(int, int, int, int, int)}
 *       to send the local player's input intents.</li>
 *   <li>Each frame, call {@link #pollReceivedSnapshots()} and iterate
 *       the returned list, finding matching {@link GameObject}s by netId
 *       and pushing positions onto their {@link NetworkTransform}.</li>
 *   <li>Call {@link #disconnect()} on shutdown.</li>
 * </ol>
 */
public class ClientNetworkManager {

    // ==========================================
    // CONSTANTS
    // ==========================================

    /** Maximum packet size (64 KB is safe for UDP). */
    private static final int MAX_PACKET_SIZE = 65507;

    // ==========================================
    // DECODED SNAPSHOT
    // ==========================================

    /** A single entity state decoded from a WORLD_SNAPSHOT packet. */
    public static final class SnapshotEntry {
        /** Network ID of the entity. */
        public final int netId;
        /** Server-authoritative X position. */
        public final float x;
        /** Server-authoritative Y position. */
        public final float y;

        public SnapshotEntry(int netId, float x, float y) {
            this.netId = netId;
            this.x = x;
            this.y = y;
        }
    }

    // ==========================================
    // FIELDS
    // ==========================================

    private final AtomicBoolean running = new AtomicBoolean(false);
    private DatagramSocket socket;
    private Thread listenerThread;
    private InetSocketAddress serverAddress;

    /** Non-blocking queue: decoded snapshots from network thread → main thread. */
    private final ConcurrentLinkedQueue<SnapshotEntry> receivedSnapshots =
            new ConcurrentLinkedQueue<>();

    /** Our assigned network ID (set after JOIN_ACK). */
    private volatile int assignedNetId = 0;

    /** Most recent day-night cycle time from server (GLOBAL_STATE packet). */
    private volatile float serverDayNightTime = 0f;
    /** True if at least one GLOBAL_STATE packet has been received. */
    private volatile boolean hasServerDayNightTime = false;

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    /**
     * Connects to a UDP server at the given host and port.
     * Sends a {@link PacketBuffer#JOIN_REQ} and waits briefly for the
     * {@link PacketBuffer#JOIN_ACK} so the client knows its assigned netId.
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
            running.set(true);

            // Start listener thread
            listenerThread = new Thread(this::listenerLoop, "Client-UDP-Listener");
            listenerThread.setDaemon(true);
            listenerThread.start();

            // Send join request
            PacketBuffer joinReq = new PacketBuffer(1);
            joinReq.writeByte(PacketBuffer.JOIN_REQ);
            sendUnsafe(joinReq);

            // Wait briefly for JOIN_ACK (poll in a tight spin — acceptable for startup)
            long deadline = System.currentTimeMillis() + 3000;
            while (assignedNetId == 0 && System.currentTimeMillis() < deadline) {
                Thread.yield();
            }

            if (assignedNetId == 0) {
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

        assignedNetId = 0;
        receivedSnapshots.clear();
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

        PacketBuffer buf = new PacketBuffer(29); // 1 + 4 + 2*4 + 2*4 + 2*4 = 29 bytes
        buf.writeByte(PacketBuffer.CLIENT_INPUT);
        buf.writeInt(assignedNetId);
        buf.writeFloat(playerX);
        buf.writeFloat(playerY);
        buf.writeInt(keyMask);
        buf.writeInt(mouseMask);
        buf.writeInt(mouseX);
        buf.writeInt(mouseY);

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
    public java.util.List<SnapshotEntry> pollReceivedSnapshots() {
        java.util.List<SnapshotEntry> out = new java.util.ArrayList<>();
        SnapshotEntry se;
        while ((se = receivedSnapshots.poll()) != null) {
            out.add(se);
        }
        return out;
    }

    // ==========================================
    // PER-PLAYER COLOR PALETTE
    // ==========================================

    /** Distinct colors for remote players, indexed by (netId - 2) modulo length. */
    private static final String[] REMOTE_COLORS = {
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
     * Returns a hex color for a remote player based on their netId.
     * netId=1 is always the local player (magenta), netId>=2 get cycling colors.
     */
    private static String colorForNetId(int netId) {
        int idx = (netId - 2) % REMOTE_COLORS.length;
        if (idx < 0) idx = 0;
        return REMOTE_COLORS[idx];
    }

    // ==========================================
    // APPLY SNAPSHOT TO SCENE (convenience, main thread)
    // ==========================================

    /**
     * Drains pending snapshots and applies them to the scene.
     * Dynamically spawns missing Network GameObjects using native engine components.
     * <p>
     * Call this from the main thread once per frame after
     * {@link #pollReceivedSnapshots()} would normally be called.
     * </p>
     *
     * @param scene the active scene to search for GameObjects / add new ones
     */
    public void applySnapshotsToScene(Scene scene) {
        java.util.List<SnapshotEntry> entries = pollReceivedSnapshots();
        if (entries.isEmpty()) return;

        long tick = System.currentTimeMillis();

        for (SnapshotEntry se : entries) {
            boolean found = false;

            // 1. Search for existing GameObject
            for (GameObject go : scene.GetGameObjects()) {
                if (!go.isActive()) continue;
                NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);

                if (identity != null && identity.netId == se.netId) {
                    NetworkTransform nt = go.GetComponent(NetworkTransform.class);
                    if (nt != null) {
                        nt.pushSnapshot(tick, se.x, se.y);
                    }
                    found = true;
                    break;
                }
            }

            // 2. If it doesn't exist locally, SPAWN IT!
            if (!found) {
                // We don't spawn the local player from snapshots (handled locally on JOIN_ACK)
                if (se.netId == this.assignedNetId) {
                    continue;
                }

                System.out.println("[Client] Spawning remote player for netId: " + se.netId
                    + " at (" + se.x + ", " + se.y + ")");

                GameObject remotePlayer = new GameObject(Math.round(se.x), Math.round(se.y), "RemotePlayer_" + se.netId);

                // Attach Network Identity
                NetworkIdentity identity = new NetworkIdentity();
                identity.netId = se.netId;
                identity.isLocalPlayer = false;
                remotePlayer.Add_Script(identity);

                // Attach Interpolation Transform
                NetworkTransform nt = new NetworkTransform();
                nt.pushSnapshot(tick, se.x, se.y); // Prime the buffer
                remotePlayer.Add_Script(nt);

                // --- Clone components from the local player's template ---
                // Find the local player GameObject and copy its visual/audio components.
                // Rules:
                //   - engine.net.*     → skip (already attached)
                //   - userScripts.*    → skip (input/gameplay, local-only)
                //   - playerScripts.*  → skip (same)
                //   - components.CameraFollowComponent → skip (camera follows local player)
                //   - everything else  → clone
                engine.GameObject localPlayer = findLocalPlayer(scene);
                if (localPlayer != null) {
                    int clonedCount = 0;
                    for (engine.ScriptObject script : localPlayer.getGameObjectScripts()) {
                        String className = script.getClass().getName();
                        if (shouldSkipCloning(className)) {
                            continue;
                        }
                        // Clone the component using its class
                        try {
                            engine.ScriptObject cloned = (engine.ScriptObject) script.getClass().getDeclaredConstructor().newInstance();
                            // Copy public field values
                            for (java.lang.reflect.Field f : script.getClass().getFields()) {
                                if (java.lang.reflect.Modifier.isTransient(f.getModifiers())) continue;
                                f.set(cloned, f.get(script));
                            }
                            // Override the color on UIShapeComponent so each remote player gets a unique color
                            if (className.equals("components.UIShapeComponent")) {
                                try {
                                    java.lang.reflect.Field colorField = cloned.getClass().getField("hexColor");
                                    colorField.set(cloned, colorForNetId(se.netId));
                                } catch (Exception ignored) {}
                            }
                            remotePlayer.Add_Script(cloned);
                            clonedCount++;
                        } catch (Exception e) {
                            System.err.println("[Client] Failed to clone component " + className + ": " + e.getMessage());
                        }
                    }
                    System.out.println("[Client] Cloned " + clonedCount + " component(s) for RemotePlayer_" + se.netId);
                } else {
                    System.err.println("[Client] WARNING: Could not find local player (isLocalPlayer=true) to clone components!"
                        + " RemotePlayer_" + se.netId + " spawned without visual components.");
                }

                scene.Add_GameObjects(remotePlayer);
            }
        }
    }

    /**
     * Returns true if the script class should NOT be cloned onto a remote player.
     * <p>
     * Package-based policy (no hardcoded user script names):
     * <ul>
     *   <li>{@code engine.net.*} — network identity/transform already attached</li>
     *   <li>{@code userScripts.*} — input/gameplay logic, local-player only</li>
     *   <li>{@code playerScripts.*} — same as userScripts</li>
     *   <li>{@code components.CameraFollowComponent} — camera follows local player only</li>
     * </ul>
     * All other components (e.g. visual/audio from {@code components.*}) are cloned.
     * </p>
     */
    private static boolean shouldSkipCloning(String className) {
        if (className == null) return true;
        if (className.startsWith("engine.net.")) return true;
        if (className.startsWith("userScripts.")) return true;
        if (className.startsWith("playerScripts.")) return true;
        if (className.equals("components.CameraFollowComponent")) return true;
        return false;
    }

    /**
     * Finds the local player GameObject in the scene by looking for
     * a NetworkIdentity with isLocalPlayer=true.
     */
    private engine.GameObject findLocalPlayer(engine.Scene scene) {
        for (engine.GameObject go : scene.GetGameObjects()) {
            NetworkIdentity ni = go.GetComponent(NetworkIdentity.class);
            if (ni != null && ni.isLocalPlayer) {
                return go;
            }
        }
        return null;
    }

    // ==========================================
    // LISTENER LOOP (background thread)
    // ==========================================

    private void listenerLoop() {
        byte[] recvBuf = new byte[MAX_PACKET_SIZE];
        DatagramPacket packet = new DatagramPacket(recvBuf, recvBuf.length);

        while (running.get()) {
            try {
                packet.setData(recvBuf);
                packet.setLength(recvBuf.length);
                socket.receive(packet);

                byte[] data = new byte[packet.getLength()];
                System.arraycopy(packet.getData(), 0, data, 0, packet.getLength());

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
            return; // Ignore empty / malformed packets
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

            default:
                // Silently ignore unknown types
                break;
        }
    }

    // ---------------------------------------------------------------
    // PACKET HANDLERS
    // ---------------------------------------------------------------

    private void handleJoinAck(PacketBuffer buf) {
        buf.readByte(); // skip header
        int netId = buf.readInt();
        if (netId > 0) {
            this.assignedNetId = netId;
        }
    }

    private void handleWorldSnapshot(PacketBuffer buf) {
        buf.readByte(); // skip header
        int count = buf.readInt();

        for (int i = 0; i < count; i++) {
            int netId    = buf.readInt();
            float x      = buf.readFloat();
            float y      = buf.readFloat();

            receivedSnapshots.add(new SnapshotEntry(netId, x, y));
        }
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

    private void handleGlobalState(PacketBuffer buf) {
        buf.readByte(); // skip header
        this.serverDayNightTime = buf.readFloat();
        this.hasServerDayNightTime = true;
    }

    // ---------------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------------

    private void sendUnsafe(PacketBuffer buf) {
        byte[] payload = buf.toByteArray();
        try {
            socket.send(new DatagramPacket(payload, payload.length, serverAddress));
        } catch (IOException e) {
            System.err.println("[Client] Send error: " + e.getMessage());
        }
    }
}