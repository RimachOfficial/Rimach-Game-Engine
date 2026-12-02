package engine;

/**
 * Implemented by scripts that need to clean up when play stops in the editor,
 * for example to clear static lists that would otherwise leak into the next run.
 */
public interface PlayStopListener {

    /** Called once for each script in the scene when the game loop stops. */
    void onPlayStopped();
}
