package engine;

/**
 * Implemented by scripts that set up when their scene starts playing: when
 * Play is pressed, or when a scene is loaded during play (a level change or
 * a restart). It is called before the scene's first frame is updated or drawn.
 */
public interface PlayStartListener {

    /**
     * Called once for each script in the scene as it starts playing.
     *
     * @param scene the scene that starts playing
     */
    void onPlayStarted(Scene scene);
}
