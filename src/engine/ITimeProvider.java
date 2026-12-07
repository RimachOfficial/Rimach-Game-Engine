package engine;

/**
 * Interface for components that provide a continuous time value,
 * typically for a day/night cycle or global time system.
 * <p>
 * The engine uses this interface to query global time without coupling
 * to specific user scripts. Any script that implements this interface
 * can serve as the scene's game clock, for example a day/night cycle or
 * story time, which the inspector can scrub.
 * </p>
 */
public interface ITimeProvider {

    /**
     * Returns the current time, as an angle where 0 to 2*PI is one full cycle.
     */
    float getTime();

    /**
     * Sets the time value directly, for example when restoring from a save.
     */
    void setTime(float t);
}