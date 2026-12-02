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

    /**
     * Fastest a player may move, in pixels per second, as checked by the server.
     * The bundled PlayerController sprints at 8 px per 60 Hz tick (480 px/s).
     */
    public static float MAX_PLAYER_SPEED = 480f;

    /** Extra allowance on {@link #MAX_PLAYER_SPEED} for network jitter and bunched packets. */
    public static float PLAYER_SPEED_TOLERANCE = 1.5f;

    /**
     * Largest distance the server accepts a player moving in {@code dtSec} seconds.
     *
     * @param dtSec time since the player's last accepted position
     * @return the distance limit in pixels
     */
    public static float maxPlayerStep(float dtSec) {
        return MAX_PLAYER_SPEED * PLAYER_SPEED_TOLERANCE * dtSec;
    }

    private GameConfig() {
        // Prevent instantiation
    }
}