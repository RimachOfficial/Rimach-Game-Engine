package engine;

/**
 * Centralized game configuration constants used by the engine and networking layer.
 * <p>
 * Separated from {@code PacketBuffer} to maintain separation of concerns:
 * protocol-level constants belong in PacketBuffer; game-level configuration
 * belongs here.
 * </p>
 */
public final class GameConfig {

    /** Default UDP port for the game server. */
    public static final int DEFAULT_PORT = 5455;

    /** Default server tick rate in Hz (20 snapshots per second). */
    public static final int DEFAULT_TICK_RATE = 20;

    /** Default spawn X position for newly connected players. */
    public static final int DEFAULT_SPAWN_X = 400;

    /** Default spawn Y position for newly connected players. */
    public static final int DEFAULT_SPAWN_Y = 300;

    /** Maximum number of client ticks without a packet before disconnection (timeout). */
    public static final int CLIENT_TIMEOUT_TICKS = 50;

    private GameConfig() {
        // Prevent instantiation
    }
}