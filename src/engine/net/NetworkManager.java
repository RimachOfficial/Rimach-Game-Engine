package engine.net;

import engine.net.NetPacket.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Network manager that wraps Java's built-in {@link ServerSocket} and {@link Socket}.
 * <p>
 * Zero external dependencies — uses pure JDK. Supports both dedicated server mode
 * and client (join) mode over TCP.
 * </p>
 *
 * <h3>Threading model</h3>
 * <ul>
 *   <li><b>Server:</b> one accept thread + one reader thread per connected client</li>
 *   <li><b>Client:</b> one reader thread for incoming packets from server</li>
 *   <li>All packet delivery callbacks happen on the reader threads — synchronize as needed</li>
 * </ul>
 */
public final class NetworkManager {

    private static final NetworkManager INSTANCE = new NetworkManager();

    private ServerSocket serverSocket;
    private Socket clientSocket;
    private boolean isServer = false;
    private boolean isClient = false;
    private volatile boolean running = false;

    /** Server-side: all connected remote clients. */
    private final List<RemoteClient> remoteClients = new CopyOnWriteArrayList<>();

    /** Client-side: the single server connection handler. */
    private ClientHandler clientHandler;

    /** Server-side: next client ID. */
    private int nextClientId = 1;

    // ==========================================
    // EVENT LISTENERS
    // ==========================================

    private Consumer<Integer> onConnected;      // Server: connection ID
    private Consumer<Integer> onDisconnected;   // Server: client ID
    private NetListener<JoinRequest> joinRequestListener;
    private NetListener<JoinAccept> joinAcceptListener;
    private NetListener<WorldSnapshot> worldSnapshotListener;
    private NetListener<SpawnObject> spawnObjectListener;
    private NetListener<DespawnObject> despawnObjectListener;
    private NetListener<GameEvent> gameEventListener;
    private NetListener<Input> inputListener;

    @FunctionalInterface
    public interface NetListener<T> {
        void onPacket(T packet);
    }

    private NetworkManager() {}

    public static NetworkManager getInstance() {
        return INSTANCE;
    }

    // ==========================================
    // SERVER MODE
    // ==========================================

    /**
     * Starts a dedicated server on the given TCP port.
     */
    public void startServer(int tcpPort) throws IOException {
        if (running) stop();
        isServer = true;
        isClient = false;
        running = true;

        serverSocket = new ServerSocket(tcpPort);
        System.out.println("[Network] Server started on port " + tcpPort);

        // Accept thread
        Thread acceptThread = new Thread(() -> {
            while (running && !serverSocket.isClosed()) {
                try {
                    Socket socket = serverSocket.accept();
                    int connId = socket.getPort(); // Use remote port as connection ID
                    RemoteClient rc = new RemoteClient(socket, connId);
                    remoteClients.add(rc);
                    rc.startReader();
                    if (onConnected != null) onConnected.accept(connId);
                    System.out.println("[Network] Client connected: " + socket.getInetAddress());
                } catch (IOException e) {
                    if (running) System.err.println("[Network] Accept error: " + e.getMessage());
                }
            }
        }, "Net-Accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    /**
     * Broadcasts an object to all connected clients.
     */
    public void broadcast(Object packet) {
        for (RemoteClient rc : remoteClients) {
            rc.send(packet);
        }
    }

    /**
     * Sends to a specific client by connection ID.
     */
    public void sendTo(int connectionId, Object packet) {
        for (RemoteClient rc : remoteClients) {
            if (rc.connectionId == connectionId) {
                rc.send(packet);
                return;
            }
        }
    }

    /**
     * Sends to all clients EXCEPT the specified connection ID.
     */
    public void sendToOthers(int excludeConnectionId, Object packet) {
        for (RemoteClient rc : remoteClients) {
            if (rc.connectionId != excludeConnectionId) {
                rc.send(packet);
            }
        }
    }

    public synchronized int assignClientId() {
        return nextClientId++;
    }

    // ==========================================
    // CLIENT MODE
    // ==========================================

    /**
     * Connects to a remote server.
     */
    public void connect(String host, int tcpPort) throws IOException {
        if (running) stop();
        isClient = true;
        isServer = false;
        running = true;

        clientSocket = new Socket(host, tcpPort);
        clientHandler = new ClientHandler(clientSocket);
        clientHandler.startReader();

        System.out.println("[Network] Connected to " + host + ":" + tcpPort);
    }

    /**
     * Sends an object to the server.
     */
    public void send(Object packet) {
        if (clientHandler != null) {
            clientHandler.send(packet);
        }
    }

    // ==========================================
    // LIFE CYCLE
    // ==========================================

    public void stop() {
        running = false;
        for (RemoteClient rc : remoteClients) {
            rc.close();
        }
        remoteClients.clear();
        if (clientHandler != null) {
            clientHandler.close();
            clientHandler = null;
        }
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        try { if (clientSocket != null) clientSocket.close(); } catch (IOException ignored) {}
        isServer = false;
        isClient = false;
        System.out.println("[Network] Stopped.");
    }

    public boolean isServer() { return isServer; }
    public boolean isClient() { return isClient; }
    public boolean isConnected() { return isClient && clientHandler != null && !clientSocket.isClosed(); }
    public int getClientCount() { return remoteClients.size(); }

    // ==========================================
    // LISTENER SETTERS
    // ==========================================

    public void onConnected(Consumer<Integer> cb) { this.onConnected = cb; }
    public void onDisconnected(Consumer<Integer> cb) { this.onDisconnected = cb; }
    public void onJoinRequest(NetListener<JoinRequest> cb) { this.joinRequestListener = cb; }
    public void onJoinAccept(NetListener<JoinAccept> cb) { this.joinAcceptListener = cb; }
    public void onWorldSnapshot(NetListener<WorldSnapshot> cb) { this.worldSnapshotListener = cb; }
    public void onSpawnObject(NetListener<SpawnObject> cb) { this.spawnObjectListener = cb; }
    public void onDespawnObject(NetListener<DespawnObject> cb) { this.despawnObjectListener = cb; }
    public void onGameEvent(NetListener<GameEvent> cb) { this.gameEventListener = cb; }
    public void onInput(NetListener<Input> cb) { this.inputListener = cb; }

    // ==========================================
    // PACKET DISPATCH (called from reader threads)
    // ==========================================

    private void dispatchPacket(int connectionId, Object packet) {
        if (packet instanceof JoinRequest && joinRequestListener != null) {
            // Server receives JoinRequest from a client
            joinRequestListener.onPacket((JoinRequest) packet);
        } else if (packet instanceof Input && inputListener != null) {
            inputListener.onPacket((Input) packet);
        } else if (packet instanceof GameEvent && gameEventListener != null) {
            gameEventListener.onPacket((GameEvent) packet);
        } else if (packet instanceof JoinAccept && joinAcceptListener != null) {
            joinAcceptListener.onPacket((JoinAccept) packet);
        } else if (packet instanceof WorldSnapshot && worldSnapshotListener != null) {
            worldSnapshotListener.onPacket((WorldSnapshot) packet);
        } else if (packet instanceof SpawnObject && spawnObjectListener != null) {
            spawnObjectListener.onPacket((SpawnObject) packet);
        } else if (packet instanceof DespawnObject && despawnObjectListener != null) {
            despawnObjectListener.onPacket((DespawnObject) packet);
        }
    }

    // ==========================================
    // REMOTE CLIENT (server-side)
    // ==========================================

    private class RemoteClient {
        final Socket socket;
        final int connectionId;
        final ObjectOutputStream out;
        final ObjectInputStream in;
        private volatile boolean clientRunning = true;

        RemoteClient(Socket socket, int connectionId) throws IOException {
            this.socket = socket;
            this.connectionId = connectionId;
            this.out = new ObjectOutputStream(socket.getOutputStream());
            this.in = new ObjectInputStream(socket.getInputStream());
        }

        void startReader() {
            Thread reader = new Thread(() -> {
                while (clientRunning && running && !socket.isClosed()) {
                    try {
                        Object packet = in.readObject();
                        dispatchPacket(connectionId, packet);
                    } catch (EOFException | SocketException e) {
                        break;
                    } catch (Exception e) {
                        if (clientRunning) System.err.println("[Network] Read error: " + e.getMessage());
                        break;
                    }
                }
                close();
                remoteClients.remove(this);
                if (onDisconnected != null) onDisconnected.accept(connectionId);
            }, "Net-Reader-" + connectionId);
            reader.setDaemon(true);
            reader.start();
        }

        void send(Object packet) {
            try {
                out.writeObject(packet);
                out.flush();
            } catch (IOException e) {
                System.err.println("[Network] Send error: " + e.getMessage());
            }
        }

        void close() {
            clientRunning = false;
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    // ==========================================
    // CLIENT HANDLER (client-side)
    // ==========================================

    private class ClientHandler {
        final Socket socket;
        final ObjectOutputStream out;
        final ObjectInputStream in;
        private volatile boolean clientRunning = true;

        ClientHandler(Socket socket) throws IOException {
            this.socket = socket;
            this.out = new ObjectOutputStream(socket.getOutputStream());
            this.in = new ObjectInputStream(socket.getInputStream());
        }

        void startReader() {
            Thread reader = new Thread(() -> {
                while (clientRunning && running && !socket.isClosed()) {
                    try {
                        Object packet = in.readObject();
                        dispatchPacket(-1, packet);
                    } catch (EOFException | SocketException e) {
                        break;
                    } catch (Exception e) {
                        if (clientRunning) System.err.println("[Network] Read error: " + e.getMessage());
                        break;
                    }
                }
                if (onDisconnected != null) onDisconnected.accept(-1);
            }, "Net-Client-Reader");
            reader.setDaemon(true);
            reader.start();
        }

        void send(Object packet) {
            try {
                out.writeObject(packet);
                out.flush();
            } catch (IOException e) {
                System.err.println("[Network] Send error: " + e.getMessage());
            }
        }

        void close() {
            clientRunning = false;
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}