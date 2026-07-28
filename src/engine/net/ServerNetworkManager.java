package engine.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import engine.GameObject;
import engine.Scene;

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
 * Call {@link #broadcastWorldSnapshot(List, Scene)} at 20 Hz from the main
 * thread to broadcast all networked entities to every connected client.
 * Each snapshot entry encodes: {@code int netId, float x, float y}.
 * </p>
 */
public class ServerNetworkManager {

    // ==========================================
    // CONSTANTS
    // ==========================================

    /** Default UDP port. */
    public static final int DEFAULT_PORT = 5455;

    /** Maximum packet size (64 KB is safe for UDP). */
    private static final int MAX_PACKET_SIZE = 65507;

    // ==========================================
    // CLIENT REPRESENTATION
    // ==========================================

    /** A connected client tracked by the server. */
    public static final class ClientEntry {
        /** Remote address (IP + port). */
        public final InetSocketAddress address;
        /** Unique network ID assigned to this client's player entity. */
        public final int netId;

        ClientEntry(InetSocketAddress address, int netId) {
            this.address = address;
            this.netId = netId;
        }
    }

    // ==========================================
    // DECODED INPUT
    // ==========================================

    /** A single client-input packet decoded on the server side. */
    public static final class ClientInput {
        /** NetId of the client that sent this input. */
        public final int netId;
        /** Client-reported X position (trusted). */
        public final float x;
        /** Client-reported Y position (trusted). */
        public final float y;
        /** Bitmask of currently-held keys (or raw analogue data). */
        public final int keyMask;
        /** Mouse buttons bitmask. */
        public final int mouseMask;
        /** Mouse X position in game coordinates. */
        public final int mouseX;
        /** Mouse Y position in game coordinates. */
        public final int mouseY;

        public ClientInput(int netId, float x, float y, int keyMask, int mouseMask, int mouseX, int mouseY) {
            this.netId = netId;
            this.x = x;
            this.y = y;
            this.keyMask = keyMask;
            this.mouseMask = mouseMask;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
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
    private final ConcurrentLinkedQueue<ClientInput> receivedInputs =
            new ConcurrentLinkedQueue<>();

    /** Non-blocking queue of new netIds that need GameObjects spawned on the main thread. */
    private final ConcurrentLinkedQueue<Integer> pendingSpawns = new ConcurrentLinkedQueue<>();

    // ==========================================
    // CONSTRUCTION
    // ==========================================

    /** Creates a server that will bind to the given port when {@link #start()} is called. */
    public ServerNetworkManager(int port) {
        this.port = port;
    }

    /** Creates a server on the default port ({@value #DEFAULT_PORT}). */
    public ServerNetworkManager() {
        this(DEFAULT_PORT);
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

        clients.clear();
        receivedInputs.clear();
        System.out.println("[Server] Stopped.");
    }

    /** Returns true if the server is currently listening. */
    public boolean isRunning() {
        return running.get();
    }

    /** Returns an unmodifiable view of connected clients. */
    public List<ClientEntry> getClients() {
        return List.copyOf(clients);
    }

    // ==========================================
    // INPUT DRAIN (main thread)
    // ==========================================

    /**
     * Drains all {@link ClientInput} packets received since the last call.
     * Must be called from the main game thread (e.g. at the start of
     * {@code SceneUpdater.updateFrame()}).
     *
     * @return a new list of decoded inputs, empty if none pending
     */
    public List<ClientInput> pollReceivedInputs() {
        List<ClientInput> out = new ArrayList<>();
        ClientInput ci;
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
            // Create a headless server-side representation of the player.
            // The server is headless — no visuals needed, just a position tracker.
            GameObject playerObj = new GameObject(400, 300, "ClientPlayer_" + newNetId);

            NetworkIdentity identity = new NetworkIdentity();
            identity.netId = newNetId;
            identity.isLocalPlayer = true;
            playerObj.Add_Script(identity);

            scene.Add_GameObjects(playerObj);
            System.out.println("[Server] Spawned placeholder for client netId " + newNetId);
        }
    }

    // ==========================================
    // WORLD SNAPSHOT BROADCAST (main thread)
    // ==========================================

    /**
     * Broadcasts the current position of all networked entities to every
     * connected client. Call at a fixed rate (e.g. 20 Hz) from the main thread.
     * <p>
     * Each entity in the snapshot is encoded as:
     * <pre>
     *   int netId  — network identity
     *   float x    — world X position
     *   float y    — world Y position
     * </pre>
     * The payload is prefixed with the {@code WORLD_SNAPSHOT} header byte
     * and a 2-byte unsigned entity count.
     * </p>
     *
     * @param networkObjects all GameObjects that have a {@link NetworkIdentity}
     *                       with a non-zero netId
     * @param scene          the active scene (used to look up positions)
     */
    public void broadcastWorldSnapshot(List<GameObject> networkObjects, Scene scene) {
        if (clients.isEmpty() || networkObjects.isEmpty()) return;

        // 1. Count only objects that have a valid NetworkIdentity
        int netCount = 0;
        for (GameObject go : networkObjects) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity != null && identity.netId != 0) {
                netCount++;
            }
        }

        if (netCount == 0) return;

        // 2. Allocate exact buffer: header (1) + count (4) + netCount * 12 bytes
        int exactSize = 1 + 4 + (netCount * 12);
        PacketBuffer buf = new PacketBuffer(exactSize);

        buf.writeByte(PacketBuffer.WORLD_SNAPSHOT);
        buf.writeInt(netCount);

        // 3. Write the payload
        for (GameObject go : networkObjects) {
            NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
            if (identity == null || identity.netId == 0) continue;

            buf.writeInt(identity.netId);
            buf.writeFloat(go.getGameObject_XPos());
            buf.writeFloat(go.getGameObject_YPos());
        }

        buf.flip();
        int payloadLen = buf.remaining();
        byte[] payload = new byte[payloadLen];
        buf.rewind();
        buf.getBuffer().get(payload);

        // 4. Send to every client
        DatagramPacket packet = new DatagramPacket(payload, payload.length);
        for (ClientEntry client : clients) {
            packet.setSocketAddress(client.address);
            try {
                socket.send(packet);
            } catch (IOException e) {
                System.err.println("[Server] Failed to send to " + client.address + ": " + e.getMessage());
            }
        }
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
                // Already connected — resend ack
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
        PacketBuffer buf = new PacketBuffer(6); // header(1) + int(4) + (padding)
        buf.writeByte(PacketBuffer.JOIN_ACK);
        buf.writeInt(netId);
        sendUnsafe(buf, recipient);
    }

    private void handleClientInput(PacketBuffer buf, InetSocketAddress sender) {
        // Skip header byte
        buf.readByte(); // type

        int netId     = buf.readInt();
        float x       = buf.readFloat();
        float y       = buf.readFloat();
        int keyMask   = buf.readInt();
        int mouseMask = buf.readInt();
        int mouseX    = buf.readInt();
        int mouseY    = buf.readInt();

        receivedInputs.add(new ClientInput(netId, x, y, keyMask, mouseMask, mouseX, mouseY));
    }

    /** @deprecated Old 5‑arg constructor kept for callers that still pass keyMask only. */
    private void handleClientInput_legacy(PacketBuffer buf, InetSocketAddress sender) {
        buf.readByte(); // type
        int netId     = buf.readInt();
        int keyMask   = buf.readInt();
        int mouseMask = buf.readInt();
        int mouseX    = buf.readInt();
        int mouseY    = buf.readInt();
        receivedInputs.add(new ClientInput(netId, 0f, 0f, keyMask, mouseMask, mouseX, mouseY));
    }

    // ---------------------------------------------------------------
    // CLIENT INPUT APPLICATION (main thread)
    // ---------------------------------------------------------------

    /**
     * Drains all pending {@link ClientInput}s and applies their
     * trusted X/Y positions directly to the corresponding
     * {@link GameObject}s in the scene.
     * <p>
     * This implements the "Trust the Client" movement model — the server
     * does no physics validation, it simply sets the GameObject's position
     * to whatever the client reported.
     * </p>
     *
     * @param scene the active scene containing the networked GameObjects
     */
    public void applyClientInputs(Scene scene) {
        List<ClientInput> inputs = pollReceivedInputs();
        if (inputs.isEmpty()) return;

        for (ClientInput input : inputs) {
            for (GameObject go : scene.GetGameObjects()) {
                if (!go.isActive()) continue;
                NetworkIdentity identity = go.GetComponent(NetworkIdentity.class);
                if (identity != null && identity.netId == input.netId) {
                    go.setGameObject_XPos(Math.round(input.x));
                    go.setGameObject_YPos(Math.round(input.y));
                    break;
                }
            }
        }
    }

    // ==========================================
    // GLOBAL STATE BROADCAST
    // ==========================================

    /**
     * Broadcasts global state (e.g. day-night cycle time) to every connected client.
     * Call once per server tick from the main thread.
     * <p>
     * Payload: header (1) + float (4) = 5 bytes
     * </p>
     *
     * @param dayNightTime the server's day-night cycle time accumulator
     */
    public void broadcastGlobalState(float dayNightTime) {
        if (clients.isEmpty()) return;

        PacketBuffer buf = new PacketBuffer(5);
        buf.writeByte(PacketBuffer.GLOBAL_STATE);
        buf.writeFloat(dayNightTime);
        buf.flip();

        byte[] payload = buf.toByteArray();
        DatagramPacket packet = new DatagramPacket(payload, payload.length);
        for (ClientEntry client : clients) {
            packet.setSocketAddress(client.address);
            try {
                socket.send(packet);
            } catch (IOException e) {
                System.err.println("[Server] Failed to send global state to " + client.address + ": " + e.getMessage());
            }
        }
    }

    // ---------------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------------

    private void sendUnsafe(PacketBuffer buf, InetSocketAddress recipient) {
        byte[] payload = buf.toByteArray();
        try {
            socket.send(new DatagramPacket(payload, payload.length, recipient));
        } catch (IOException e) {
            System.err.println("[Server] Send error to " + recipient + ": " + e.getMessage());
        }
    }
}