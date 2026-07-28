package engine.net;

import java.io.Serializable;
import java.util.Arrays;

/**
 * All network packet types used by the Rimach Engine multiplayer system.
 * <p>
 * Uses standard Java {@link Serializable} — no external libraries needed.
 * Every packet is a simple POJO that Kryo/KryoNet would serialize, but we
 * use Java's built-in {@link java.io.ObjectOutputStream} instead.
 * </p>
 *
 * <h3>Packet flow</h3>
 * <ul>
 *   <li>Client sends {@link Input} packets every frame (30 Hz)</li>
 *   <li>Server broadcasts {@link WorldSnapshot} packets to all clients (15 Hz)</li>
 *   <li>Server sends {@link SpawnObject} / {@link DespawnObject} on entity lifecycle events</li>
 *   <li>Client sends {@link JoinRequest} on connect, server replies with {@link JoinAccept}</li>
 *   <li>Game logic events use {@link GameEvent}</li>
 * </ul>
 *
 * <p>All packet classes are inner classes of this container for convenient registration.</p>
 */
public final class NetPacket implements Serializable {
    private static final long serialVersionUID = 1L;

    private NetPacket() {}

    // ==========================================
    // CONNECTION LIFECYCLE
    // ==========================================

    /**
     * Sent by a newly connected client to request joining the game.
     */
    public static class JoinRequest implements Serializable {
        private static final long serialVersionUID = 1L;
        public String playerName = "Player";
        public String prefabName = "Player";
        public int clientId = -1;
    }

    /**
     * Sent by the server in response to a JoinRequest.
     */
    public static class JoinAccept implements Serializable {
        private static final long serialVersionUID = 1L;
        public int clientId;
        public int playerNetworkId;
        public String sceneName;
        public long serverTick;
    }

    // ==========================================
    // INPUT
    // ==========================================

    /**
     * Sent by the client to the server.
     * Contains the current state of all keys and mouse the player is holding.
     */
    public static class Input implements Serializable {
        private static final long serialVersionUID = 1L;
        public int clientId;
        public long tick;
        public boolean[] keysDown;
        public boolean[] mouseDown;
        public float mouseX;
        public float mouseY;
    }

    // ==========================================
    // WORLD STATE
    // ==========================================

    /**
     * A snapshot of an entity's position and state on the server.
     */
    public static class EntityState implements Serializable {
        private static final long serialVersionUID = 1L;
        public int networkId;
        public float x;
        public float y;
        public boolean active;
        public float hp;
        public int animState;
        public String customData;
    }

    /**
     * Broadcast by the server at ~15 Hz containing all entity states.
     */
    public static class WorldSnapshot implements Serializable {
        private static final long serialVersionUID = 1L;
        public long tick;
        public int serverFps;
        public EntityState[] entities;
    }

    // ==========================================
    // ENTITY LIFECYCLE
    // ==========================================

    /**
     * Sent by the server when a new networked object is created.
     */
    public static class SpawnObject implements Serializable {
        private static final long serialVersionUID = 1L;
        public int networkId;
        public String prefabName;
        public float x;
        public float y;
        public int ownerClientId;
    }

    /**
     * Sent by the server when a networked object is destroyed.
     */
    public static class DespawnObject implements Serializable {
        private static final long serialVersionUID = 1L;
        public int networkId;
    }

    // ==========================================
    // GAME EVENTS
    // ==========================================

    /**
     * Generic one-shot game event.
     */
    public static class GameEvent implements Serializable {
        private static final long serialVersionUID = 1L;
        public String eventType;
        public int senderId;
        public String payload;
    }
}