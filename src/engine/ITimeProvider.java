package engine;

/**
 * Interface for components that provide a continuous time value,
 * typically for a day/night cycle or global time system.
 * <p>
 * The engine uses this interface to query global time without coupling
 * to specific user scripts. Any script that implements this interface
 * can serve as the time provider for network broadcasts and rendering.
 * </p>
 */
public interface ITimeProvider {

    /**
     * Returns the current accumulated time value.
     * Used by the server to broadcast global time state to clients.
     */
    float getTime();

    /**
     * Sets the time value directly. Used when a server broadcasts its
     * time state to clients, or when restoring from a save.
     */
    void setTime(float t);
}