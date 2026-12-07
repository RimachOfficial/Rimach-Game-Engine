package engine;

/**
 * Implemented by scripts that want to know when a new scene was loaded during
 * play. Kept objects (see {@link SceneLoader#keepOnLoad(GameObject)}) use it
 * to find what the new scene holds, since they are not told play started
 * again. It is called after the kept objects have been carried into the new
 * scene and before its first frame.
 */
public interface SceneLoadListener {

    /**
     * Called once for each script in the newly loaded scene, kept ones included.
     *
     * @param scene the scene that was just loaded and now plays
     */
    void onSceneLoaded(Scene scene);
}
